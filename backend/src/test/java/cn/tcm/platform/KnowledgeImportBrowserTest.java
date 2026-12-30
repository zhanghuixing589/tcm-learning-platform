package cn.tcm.platform;

import cn.tcm.platform.content.ContentSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.UUID;
import java.util.concurrent.TimeUnit;
import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named="TCM_IMPORT_BROWSER",matches="1")
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
    "tcm.jobs.enabled=false","tcm.index.jobs-enabled=false","tcm.security.allowed-origins=http://127.0.0.1:19458"})
class KnowledgeImportBrowserTest {
    @Autowired ContentSupport c;
    @Autowired PasswordEncoder passwords;
    @LocalServerPort int port;

    @Test void syntheticLargeFile() throws Exception {
        assertThat(c.db.queryForObject("SELECT DATABASE()",String.class))
            .matches("qa_q0_[a-f0-9]{32}").isEqualTo(System.getenv("TCM_QA_TEST_SCHEMA"));
        String username="k1_"+UUID.randomUUID().toString().substring(0,10);
        String secret="K1!a"+UUID.randomUUID();
        long owner=c.insert("INSERT INTO sys_users(username,password_hash,nickname) VALUES(?,?,?)",
            username,passwords.encode(secret),"整理人员");
        c.db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code IN ('LEARNER','CONTRIBUTOR')",owner);
        long doc=c.insert("INSERT INTO source_documents(title,source_type,source_url,submitted_by,review_state,rights_status,license_type,copyright_source,authorization_scope,public_reading_allowed,quote_display_allowed) VALUES('合成依据','WEB','https://example.test',?,'APPROVED','DECLARED','AUTHORIZED','测试','站内引用',1,1)",owner);
        for(String name:java.util.List.of("合成甲药","合成乙药")){
            long resource=c.insert("INSERT INTO content_resources(resource_type,owner_id) VALUES('KNOWLEDGE',?)",owner);
            long revision=c.insert("INSERT INTO content_revisions(resource_id,version_no,title,body,created_by,revision_state,approved_at) VALUES(?,1,?,'合成正文',?,'APPROVED',UTC_TIMESTAMP(3))",resource,name,owner);
            c.db.update("INSERT INTO knowledge_entries(resource_id,knowledge_type,canonical_name) VALUES(?,'HERB',?)",resource,name);
            c.db.update("INSERT INTO knowledge_revision_names(revision_id,knowledge_type,canonical_name) VALUES(?,'HERB',?)",revision,name);
            c.db.update("INSERT INTO knowledge_revision_aliases(revision_id,alias) VALUES(?,'测试共称')",revision);
            c.db.update("INSERT INTO revision_evidence(revision_id,document_id,location_label,quote_text) VALUES(?,?,'首页','原文')",revision,doc);
            c.db.update("UPDATE content_resources SET published_revision_id=?,visibility_status='PUBLISHED' WHERE id=?",revision,resource);
        }
        var pb=new ProcessBuilder("node","../frontend/e2e/knowledge-import-live.cjs",""+port,username)
            .redirectErrorStream(true).redirectOutput(new java.io.File("../runtime/k3-live-step.log"));
        pb.environment().put("K1_PASSWORD",secret);
        var browser=pb.start();
        try{
            assertThat(browser.waitFor(300,TimeUnit.SECONDS)).isTrue();
            assertThat(browser.exitValue()).isZero();
        } finally {if(browser.isAlive())browser.destroyForcibly();}
        assertThat(c.count("SELECT COUNT(*) FROM knowledge_import_rows s JOIN knowledge_import_batches b ON s.batch_id=b.id WHERE b.owner_id=?",owner)).isEqualTo(46932);
        assertThat(c.count("SELECT COUNT(*) FROM knowledge_import_rows s JOIN knowledge_import_batches b ON s.batch_id=b.id WHERE b.owner_id=? AND s.herb_revision_id IS NOT NULL",owner)).isOne();
        assertThat(c.count("SELECT COUNT(*) FROM content_resources WHERE owner_id=? AND visibility_status='DRAFT'",owner)).isEqualTo(2);
        assertThat(c.count("""
            SELECT COUNT(*) FROM formula_ingredients i JOIN revision_evidence e
            ON e.id=i.evidence_id AND e.revision_id=i.formula_revision_id
            JOIN content_resources r ON r.id=i.formula_resource_id
            WHERE r.owner_id=? AND e.document_id=? AND i.role='UNSPECIFIED'
            AND ((i.sort_order=0 AND i.dose_value=2 AND i.dose_unit='钱')
              OR (i.sort_order=1 AND i.dose_value=3 AND i.dose_unit='分'))
            """,owner,doc)).isEqualTo(2);
    }
}
