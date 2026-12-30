package cn.tcm.platform;

import cn.tcm.platform.content.ContentSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named="TCM_HERB_BROWSER",matches="1")
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
    "tcm.jobs.enabled=false","tcm.index.jobs-enabled=false","tcm.security.allowed-origins=http://127.0.0.1:19459"})
class HerbImageBrowserTest {
    @Autowired ContentSupport c;
    @Autowired PasswordEncoder passwords;
    @LocalServerPort int port;

    private long account(String name,String hash,String role) {
        long user=c.insert("INSERT INTO sys_users(username,password_hash,nickname) VALUES(?,?,?)",name,hash,name);
        c.db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code IN ('LEARNER',?)",user,role);
        return user;
    }

    @Test void publishedGalleryAndRevision() throws Exception {
        assertThat(c.db.queryForObject("SELECT DATABASE()",String.class))
            .matches("qa_q0_[a-f0-9]{32}").isEqualTo(System.getenv("TCM_QA_TEST_SCHEMA"));
        String prefix="k4_"+UUID.randomUUID().toString().substring(0,10);
        String secret="K4!a"+UUID.randomUUID();
        String hash=passwords.encode(secret);
        long author=account(prefix+"a",hash,"CONTRIBUTOR");
        long reviewer=account(prefix+"r",hash,"PROFESSIONAL_REVIEWER");
        account(prefix+"v",hash,"LEARNER");
        long verifier=account(prefix+"s","unused","ADMIN");
        long domain=c.insert("INSERT INTO professional_domains(code,name,keywords) VALUES(?,?,JSON_ARRAY('K4样本'))",prefix,"图集验收领域");
        c.db.update("""
            INSERT INTO professional_authorizations(user_id,domain_id,operation,starts_at,expires_at,status,evidence,verified_by)
            VALUES(?,?,'KNOWLEDGE_REVIEW',UTC_TIMESTAMP(3)-INTERVAL 1 DAY,UTC_TIMESTAMP(3)+INTERVAL 1 DAY,'ACTIVE','K4 fixture',?)
            """,reviewer,domain,verifier);
        long doc=c.insert("""
            INSERT INTO source_documents(title,source_type,source_url,submitted_by,review_state,rights_status,license_type,
                copyright_source,authorization_scope,public_reading_allowed,quote_display_allowed)
            VALUES('K4合成依据','WEB','https://example.test',?,'APPROVED','DECLARED','AUTHORIZED','测试','站内引用',1,1)
            """,author);

        Path log=Path.of("../runtime/k4-live-step.log");
        var pb=new ProcessBuilder("node","../frontend/e2e/herb-images-live.cjs",""+port,prefix)
            .redirectErrorStream(true).redirectOutput(log.toFile());
        pb.environment().put("K4_PASSWORD",secret);
        var child=pb.start();
        try {
            long deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(5);
            while(!child.waitFor(500,TimeUnit.MILLISECONDS) && System.nanoTime()<deadline) {
                if(!Files.readString(log).contains("READY_FOR_SUSPENSION")) continue;
                var versions=c.db.queryForList("""
                    SELECT v.revision_state,r.published_revision_id=v.id AS current_version,
                           GROUP_CONCAT(i.image_id ORDER BY i.position_no) AS photos
                    FROM content_resources r JOIN content_revisions v ON v.resource_id=r.id
                    JOIN herb_revision_images i ON i.revision_id=v.id
                    JOIN review_tasks t ON t.revision_id=v.id AND t.reviewer_id=?
                    WHERE r.owner_id=? GROUP BY v.id,r.published_revision_id ORDER BY v.version_no
                    """,reviewer,author);
                assertThat(versions).hasSize(2);
                var first=versions.get(0);
                var second=versions.get(1);
                assertThat(first.get("revision_state")).isEqualTo("APPROVED");
                assertThat(second.get("revision_state")).isEqualTo("APPROVED");
                assertThat(((Number)second.get("current_version")).intValue()).isOne();
                String[] photos=first.get("photos").toString().split(",");
                assertThat(photos).hasSize(2);
                assertThat(second.get("photos").toString()).isEqualTo(photos[1]);
                assertThat(c.db.update("UPDATE source_documents SET availability='SUSPENDED' WHERE id=? AND submitted_by=?",doc,author)).isOne();
                child.getOutputStream().write(10);
                child.getOutputStream().flush();
                break;
            }
            assertThat(child.waitFor(45,TimeUnit.SECONDS)).isTrue();
            assertThat(child.exitValue()).as("See runtime/k4-live-step.log").isZero();
            assertThat(Files.readString(log)).contains("SUSPENDED_IMAGES_DENIED");
        } finally {
            if(child.isAlive()) child.destroyForcibly();
        }
    }
}
