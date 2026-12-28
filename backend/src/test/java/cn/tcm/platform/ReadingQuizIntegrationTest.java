package cn.tcm.platform;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.learning.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties="tcm.jobs.enabled=false") @Transactional
class ReadingQuizIntegrationTest {
    @Autowired QuestionBank bank;
    @Autowired ReadingQuiz quiz;
    @Autowired ContentSupport c;
    record Fixture(long author,long reader,long reviewer,long revision,long doc){}
    long user(String role){String uuid=UUID.randomUUID().toString().replace("-","");long user=c.insert("INSERT INTO sys_users(username,password_hash,nickname) VALUES(?,?,'阅读自测')","rq_"+uuid,"unused-test-hash");c.db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code IN ('LEARNER',?)",user,role);return user;}
    Fixture fixture(){
        long owner=user("CONTRIBUTOR"),contributor=user("CONTRIBUTOR"),other=user("CONTRIBUTOR"),reviewer=user("PROFESSIONAL_REVIEWER");String uuid=UUID.randomUUID().toString();
        long doc=c.insert("INSERT INTO source_documents(title,source_type,source_url,submitted_by,review_state,rights_status,license_type,copyright_source,authorization_scope,public_reading_allowed,quote_display_allowed) VALUES('已审依据','WEB','https://example.test',?,'APPROVED','DECLARED','AUTHORIZED','专项作者','站内引用',1,1)",owner);
        long resource=c.insert("INSERT INTO content_resources(resource_type,owner_id) VALUES('KNOWLEDGE',?)",owner);
        long base=c.insert("INSERT INTO content_revisions(resource_id,version_no,title,body,created_by,revision_state,approved_at) VALUES(?,1,'正式标题','正式正文',?,'APPROVED',UTC_TIMESTAMP(3))",resource,owner);
        c.db.update("INSERT INTO knowledge_entries(resource_id,knowledge_type,canonical_name) VALUES(?,'CONCEPT',?)",resource,"正式规范"+uuid);c.db.update("INSERT INTO knowledge_revision_names(revision_id,knowledge_type,canonical_name) VALUES(?,'CONCEPT',?)",base,"正式规范"+uuid);
        c.db.update("INSERT INTO revision_evidence(revision_id,document_id,location_label,quote_text) VALUES(?,?,'第1页','引用原文')",base,doc);c.db.update("UPDATE content_resources SET published_revision_id=?,visibility_status='PUBLISHED' WHERE id=?",base,resource);
        long task=c.insert("INSERT INTO review_tasks(revision_id,submitted_by) VALUES(?,?)",base,owner);
        ProfessionalReviewFixtures.task(c.db,reviewer,task);
        return new Fixture(contributor,other,reviewer,base,doc);
    }
    long post(Fixture f,String type,List<String> correct){
        var options=type.equals("TRUE_FALSE")?List.of("正确","错误"):List.of("甲","乙","丙");
        return Long.parseLong(bank.submit(f.author,new QuestionBank.Input(""+f.revision,type,"原文提到哪些内容？",options,correct,"对照原文")).get("id").toString());
    }
    void approve(Fixture f,long id){bank.decide(f.reviewer,id,new QuestionBank.Decision(true,"已核对"));}
    @Test void independentReview(){
        var f=fixture();
        long q=post(f,"SINGLE",List.of("A"));
        assertEquals(0L,quiz.available(f.revision).get("count"));
        assertTrue(bank.list(f.reviewer,"review",1).stream().anyMatch(row->(""+q).equals(row.get("id"))));
        approve(f,q);
        assertEquals(1L,quiz.available(f.revision).get("count"));
        assertThrows(ApiException.class,()->approve(f,q));
    }
    @Test void revokedScopeHidesPendingQuestionsAndPreventsDecision(){
        var f=fixture();
        long q=post(f,"TRUE_FALSE",List.of("A"));
        assertEquals(1,bank.list(f.reviewer,"review",1).size());
        c.db.update("UPDATE professional_authorizations SET starts_at=UTC_TIMESTAMP(3)-INTERVAL 3 DAY, expires_at=UTC_TIMESTAMP(3)-INTERVAL 1 DAY WHERE user_id=?",f.reviewer);
        assertTrue(bank.list(f.reviewer,"review",1).isEmpty());
        assertEquals(404,assertThrows(ApiException.class,()->approve(f,q)).status);
    }
    @Test void invalidAnswerKey(){
        var f=fixture();
        assertThrows(ApiException.class,()->post(f,"MULTIPLE",List.of("A","A")));
    }
    @Test void noSelfReview(){
        var f=fixture();
        c.db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code='CONTRIBUTOR'",f.reviewer);
        var self=new Fixture(f.reviewer,f.reader,f.reviewer,f.revision,f.doc);
        long q=post(self,"TRUE_FALSE",List.of("B"));
        assertThrows(ApiException.class,()->approve(f,q));
    }
    @Test void cannotSubmitSomeoneElsesAttempt(){
        var f=fixture();
        approve(f,post(f,"SINGLE",List.of("A")));
        var a=quiz.start(f.reader,new ReadingQuiz.Start(""+f.revision,UUID.randomUUID(),null));
        long id=Long.parseLong(a.get("id").toString());
        assertEquals(404,assertThrows(ApiException.class,()->quiz.submit(f.author,id,new ReadingQuiz.Answers(Map.of()))).status);
    }
    @Test void replacedKnowledgeStopsSubmission(){
        var f=fixture();
        approve(f,post(f,"TRUE_FALSE",List.of("A")));
        var a=quiz.start(f.reader,new ReadingQuiz.Start(""+f.revision,UUID.randomUUID(),null));
        long id=Long.parseLong(a.get("id").toString());
        c.db.update("UPDATE content_resources SET visibility_status='SUSPENDED',published_revision_id=NULL WHERE published_revision_id=?",f.revision);
        assertEquals(0L,quiz.available(f.revision).get("count"));
        assertEquals(409,assertThrows(ApiException.class,()->quiz.submit(f.reader,id,new ReadingQuiz.Answers(Map.of()))).status);
    }
    @SuppressWarnings("unchecked")
    @Test void snapshotScoreRetryAndExpiry(){
        var f=fixture();
        approve(f,post(f,"SINGLE",List.of("A")));
        approve(f,post(f,"TRUE_FALSE",List.of("A")));
        approve(f,post(f,"MULTIPLE",List.of("A","B")));
        var start=new ReadingQuiz.Start(""+f.revision,UUID.randomUUID(),null);
        var a=quiz.start(f.reader,start);
        assertEquals(a,quiz.start(f.reader,start));
        assertFalse(a.toString().contains("correct"));
        assertFalse(a.toString().contains("explanation"));
        var answers=new HashMap<String,List<String>>();
        for(var item:(List<Map<String,Object>>)a.get("items"))answers.put(item.get("id").toString(),List.of("A"));
        long id=Long.parseLong(a.get("id").toString());
        var result=quiz.submit(f.reader,id,new ReadingQuiz.Answers(answers));
        assertEquals(2,((Number)result.get("score")).intValue());
        assertEquals(result,quiz.submit(f.reader,id,new ReadingQuiz.Answers(Map.of())));
        assertEquals(1,c.count("SELECT SUM(wrong_count) FROM user_wrong_questions WHERE user_id=?",f.reader));
        var retry=quiz.start(f.reader,new ReadingQuiz.Start(""+f.revision,UUID.randomUUID(),""+id));
        var items=(List<Map<String,Object>>)retry.get("items");
        assertEquals(1,items.size());
        var second=quiz.submit(f.reader,Long.parseLong(retry.get("id").toString()),new ReadingQuiz.Answers(Map.of(items.get(0).get("id").toString(),List.of("B","A"))));
        assertEquals(1,((Number)second.get("score")).intValue());
        assertEquals(2,quiz.history(f.reader,1).size());
        c.db.update("UPDATE source_documents SET availability='SUSPENDED' WHERE id=?",f.doc);
        assertEquals(0L,quiz.available(f.revision).get("count"));
        assertEquals(List.of(),quiz.view(f.reader,id).get("items"));
        assertEquals(404,assertThrows(ApiException.class,()->quiz.view(f.author,id)).status);
    }
}
