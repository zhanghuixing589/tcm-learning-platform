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

@EnabledIfEnvironmentVariable(named="TCM_HOME_LEARNING_BROWSER",matches="1")
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
    "tcm.jobs.enabled=false","tcm.index.jobs-enabled=false","tcm.security.allowed-origins=http://127.0.0.1:19457"})
class HomeLearningBrowserTest {
    @Autowired ContentSupport c;
    @Autowired PasswordEncoder passwords;
    @LocalServerPort int port;

    private long person(String username,String nickname,String role,String hash){
        long actor=c.insert("INSERT INTO sys_users(username,password_hash,nickname) VALUES(?,?,?)",username,hash,nickname);
        c.db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code IN ('LEARNER',?)",actor,role);
        return actor;
    }
    private long post(long author,long section,String type,String title,String body){
        long id=c.insert("INSERT INTO content_resources(resource_type,owner_id) VALUES(?,?)",type,author);
        long v=c.insert("INSERT INTO content_revisions(resource_id,version_no,title,body,created_by,revision_state,approved_at) VALUES(?,1,?,?,?,'APPROVED',UTC_TIMESTAMP(3))",id,title,body,author);
        c.db.update("UPDATE content_resources SET visibility_status='PUBLISHED',published_revision_id=?,published_at=UTC_TIMESTAMP(3) WHERE id=?",v,id);
        c.db.update("INSERT INTO community_post_profiles(resource_id,section_id) VALUES(?,?)",id,section);
        return id;
    }
    @Test void throughBrowser() throws Exception {
        assertThat(c.db.queryForObject("SELECT DATABASE()",String.class))
            .matches("qa_q0_[a-f0-9]{32}").isEqualTo(System.getenv("TCM_QA_TEST_SCHEMA"));
        String uuid=UUID.randomUUID().toString(),prefix="hl_"+uuid.substring(0,8);
        String secret="V5!a"+UUID.randomUUID(), hash=passwords.encode(secret);
        long owner=person(prefix+"a","本草读者","CONTRIBUTOR",hash);
        long reviewer=person(prefix+"b","专业审核","PROFESSIONAL_REVIEWER",hash);
        long reader=person(prefix+"c","青禾","LEARNER",hash);
        long other=person(prefix+"d","林间拾页","LEARNER",hash);
        long doc=c.insert("INSERT INTO source_documents(title,source_type,source_url,submitted_by,review_state,rights_status,license_type,copyright_source,authorization_scope,public_reading_allowed,quote_display_allowed) VALUES('已审依据','WEB','https://example.test',?,'APPROVED','DECLARED','AUTHORIZED','专项作者','站内引用',1,1)",owner);
        long resource=c.insert("INSERT INTO content_resources(resource_type,owner_id) VALUES('KNOWLEDGE',?)",owner);
        long base=c.insert("INSERT INTO content_revisions(resource_id,version_no,title,body,created_by,revision_state,approved_at) VALUES(?,1,'古籍阅读中的四时','古人以春、夏、秋、冬为四时。阅读古籍时，可以结合上下文辨认季节与时令。',?,'APPROVED',UTC_TIMESTAMP(3))",resource,owner);
        c.db.update("INSERT INTO knowledge_entries(resource_id,knowledge_type,canonical_name) VALUES(?,'CONCEPT',?)",resource,"四时");c.db.update("INSERT INTO knowledge_revision_names(revision_id,knowledge_type,canonical_name) VALUES(?,'CONCEPT',?)",base,"四时");
        c.db.update("INSERT INTO revision_evidence(revision_id,document_id,location_label,quote_text) VALUES(?,?,'第1页','引用原文')",base,doc);c.db.update("UPDATE content_resources SET published_revision_id=?,visibility_status='PUBLISHED' WHERE id=?",base,resource);
        long task=c.insert("INSERT INTO review_tasks(revision_id,submitted_by) VALUES(?,?)",base,owner);
        ProfessionalReviewFixtures.task(c.db,reviewer,task);

        person(prefix+"e","初读","LEARNER",hash);
        long section=c.db.queryForObject("SELECT id FROM community_sections WHERE code='purpose-discussion'",Long.class);
        long second=c.db.queryForObject("SELECT id FROM community_sections WHERE id<>? AND active=1 AND code<>'legacy-content' LIMIT 1",Long.class,section);
        long seed=post(owner,section,"POST","整理古籍的读书笔记","你平时怎样整理不同版本的注释？");
        long match=post(other,section,"ARTICLE","四时与节气，读古书时如何区分？","从同一段原文开始，试着对照不同版本，看看古人如何描述季节。");
        long popular=post(owner,second,"POST","你读的第一本本草书是什么？","想和大家聊聊选书时最看重的内容。");
        c.db.update("INSERT INTO resource_likes(user_id,resource_id) VALUES(?,?),(?,?)",reader,seed,reviewer,popular);
        var pb=new ProcessBuilder("node","../frontend/e2e/home-learning-live.cjs",""+port,prefix,""+resource,""+match,""+popular)
            .redirectErrorStream(true).redirectOutput(new java.io.File("../runtime/home-learning-step.log"));
        pb.environment().put("HOME_TEST_PASSWORD",secret);
        var browser=pb.start();
        try {
            assertThat(browser.waitFor(300,TimeUnit.SECONDS)).isTrue();
            assertThat(browser.exitValue()).isZero();
        } finally { if(browser.isAlive())browser.destroyForcibly(); }
        assertThat(c.count("SELECT COUNT(*) FROM quiz_attempts WHERE user_id=? AND status='SUBMITTED'",reader)).isEqualTo(2);
        assertThat(c.count("SELECT COUNT(*) FROM user_wrong_questions WHERE user_id=? AND review_state='REVIEWED'",reader)).isEqualTo(1);
        assertThat(c.count("SELECT COUNT(*) FROM behavior_events WHERE user_id=? AND behavior_type='RECOMMEND_CLICK'",reader)).isEqualTo(1);
        assertThat(c.count("SELECT COUNT(*) FROM recommendation_feedback WHERE user_id=?",reader)).isZero();
    }
}
