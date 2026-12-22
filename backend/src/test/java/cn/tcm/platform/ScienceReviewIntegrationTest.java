package cn.tcm.platform;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

class ScienceReviewIntegrationTest extends ScienceWorkflowFixtures {
    @Test void unresolvedRiskCannotPublishEvenAfterAProfessionalApprovesFacts()throws Exception{
        var owner=user("CONTRIBUTOR");var operator=user("CONTENT_OPERATOR");var expert=user("PROFESSIONAL_REVIEWER");var r=submit(owner,ready(owner,"Unclassifiable fixture content"));String ops=task(r,"OPERATIONS");claim(operator,ops);risk(operator,r,"UNKNOWN",200);decide(operator,ops,"APPROVED",200);String task=refer(operator,owner,r).path("taskId").asText();String domain=authorize(expert,task);confirm(expert,task,List.of(domain));claim(expert,task);decide(expert,task,"APPROVED",200);assertThat(current(owner,r).path("professionalState").asText()).isEqualTo("APPROVED");publish(operator,current(owner,r),409);
    }
    @Test void jointDisputeRequiresAllThemesAndCanRestartWithoutLosingHistoricalOpinions()throws Exception{
        var owner=user("CONTRIBUTOR");var operator=user("CONTENT_OPERATOR");var original=user("PROFESSIONAL_REVIEWER");var a=user("PROFESSIONAL_REVIEWER");var b=user("PROFESSIONAL_REVIEWER");var c=user("PROFESSIONAL_REVIEWER");var d=user("PROFESSIONAL_REVIEWER");var admin=user("ADMIN");
        var r=submit(owner,ready(owner,"疾病诊疗与用药剂量"));String ops=task(r,"OPERATIONS");claim(operator,ops);risk(operator,r,"HIGH",200);decide(operator,ops,"APPROVED",200);String base=refer(operator,owner,r).path("taskId").asText();String one=authorize(original,base),two=authorize(original,base);confirm(original,base,List.of(one,two));claim(original,base);
        post(original,"/api/v1/reviews/"+base+"/decisions",Map.of("lockVersion",detail(original,base).path("lockVersion").asInt(),"decision","REJECTED","note","Cross-theme evidence conflicts","scienceOpinions",List.of(Map.of("domainId",one,"outcome","CONFLICT","note","Theme one conflicts","evidence",List.of("First reference")),Map.of("domainId",two,"outcome","CONFLICT","note","Theme two conflicts","evidence",List.of("Second reference")))),200);
        var sc=call(as(admin,get("/api/v1/science/cases")),200).get(0);String path="/api/v1/science/cases/"+sc.path("id").asText()+"/coordinate";grant(admin,a,one);grant(admin,b,two);grant(admin,c,one);grant(admin,d,two);
        post(admin,path,Map.of("lockVersion",sc.path("lockVersion").asInt(),"basis","Incomplete scope","assignments",List.of(Map.of("reviewerId",Long.toString(a.id()),"domainIds",List.of(one)))),409);
        var assigned=post(admin,path,Map.of("lockVersion",sc.path("lockVersion").asInt(),"basis","Joint independent review","assignments",List.of(Map.of("reviewerId",Long.toString(a.id()),"domainIds",List.of(one)),Map.of("reviewerId",Long.toString(b.id()),"domainIds",List.of(two)))),200);
        String ta=assigned.path("tasks").get(0).path("id").asText(),tb=assigned.path("tasks").get(1).path("id").asText();claim(a,ta);decide(a,ta,"APPROVED",200);publish(operator,current(owner,r),409);claim(b,tb);
        post(b,"/api/v1/reviews/"+tb+"/decisions",Map.of("lockVersion",detail(b,tb).path("lockVersion").asInt(),"decision","REJECTED","note","Still unresolved","scienceOpinions",List.of(Map.of("domainId",two,"outcome","CONFLICT","note","Requires another independent review","evidence",List.of("New conflicting reference")))),200);
        sc=call(as(admin,get("/api/v1/science/cases/"+sc.path("id").asText())),200);assertThat(sc.path("status").asText()).isEqualTo("OPEN");
        assigned=post(admin,path,Map.of("lockVersion",sc.path("lockVersion").asInt(),"basis","New independent round","assignments",List.of(Map.of("reviewerId",Long.toString(c.id()),"domainIds",List.of(one)),Map.of("reviewerId",Long.toString(d.id()),"domainIds",List.of(two)))),200);
        String tc=assigned.path("tasks").get(2).path("id").asText(),td=assigned.path("tasks").get(3).path("id").asText();claim(c,tc);decide(c,tc,"APPROVED",200);claim(d,td);decide(d,td,"APPROVED",200);publish(operator,current(owner,r),200);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM science_professional_opinions WHERE revision_id=?",Long.class,r.path("revisionId").asLong())).isEqualTo(6);
    }
    @Test void lowRiskOperationsApprovalDoesNotPublishOrCreateSource()throws Exception{
        var owner=user("CONTRIBUTOR");var operator=user("CONTENT_OPERATOR");long sources=db.queryForObject("SELECT COUNT(*) FROM source_documents",Long.class);
        var r=submit(owner,ready(owner,"中医历史与文化人物文献介绍"));String task=task(r,"OPERATIONS");claim(operator,task);
        risk(operator,r,"LOW",200);decide(operator,task,"APPROVED",200);
        var v=call(as(owner,get("/api/v1/science/resources/"+r.path("id").asText())),200);
        var inbox=call(as(owner,get("/api/v1/me/notifications").param("category","BUSINESS").param("subcategory","SCIENCE")),200);
        assertThat(inbox.path("items").get(0).path("title").asText()).isEqualTo("科普运营审核通过");
        assertThat(inbox.path("items").get(1).path("kind").asText()).isEqualTo("SCIENCE_SUBMITTED");
        assertThat(inbox.toString()).doesNotContain("SCIENCE_PUBLISHED");
        assertThat(v.path("reviewState").asText()).isEqualTo("APPROVED");assertThat(v.path("professionalState").asText()).isEqualTo("NOT_REQUIRED");assertThat(v.path("publicationState").asText()).isEqualTo("DRAFT");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM source_documents",Long.class)).isEqualTo(sources);
    }
    @Test void highRiskCannotBeExemptedByOperatorAndUnknownCannotPublish()throws Exception{
        var owner=user("CONTRIBUTOR");var operator=user("CONTENT_OPERATOR");var r=submit(owner,ready(owner,"孕妇用药剂量与药物禁忌，针灸操作安全性声明"));String task=task(r,"OPERATIONS");claim(operator,task);
        risk(operator,r,"LOW",409);decide(operator,task,"APPROVED",409);
        risk(operator,r,"HIGH",200);decide(operator,task,"APPROVED",200);
        var current=call(as(owner,get("/api/v1/science/resources/"+r.path("id").asText())),200);
        post(operator,"/api/v1/science/resources/"+r.path("id").asText()+"/publish",Map.of("revisionId",r.path("revisionId").asText(),"lockVersion",current.path("lockVersion").asInt()),409);
    }
    @Test void contributorCannotClassifyRiskAndMultiRoleCannotReviewOwnSubmission()throws Exception{
        var owner=user("CONTRIBUTOR");var r=submit(owner,ready(owner,"中医历史文化"));risk(owner,r,"LOW",403);
        db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code='CONTENT_OPERATOR'",owner.id());sqlSession.clearCache();
        post(owner,"/api/v1/reviews/"+task(r,"OPERATIONS")+"/claim",Map.of("lockVersion",0),403);
    }
    @Test void professionalDecisionIsScopedVersionBoundAndNeverPublishesAutomatically()throws Exception{
        var owner=user("CONTRIBUTOR");var operator=user("CONTENT_OPERATOR");var reviewer=user("PROFESSIONAL_REVIEWER");var outsider=user("PROFESSIONAL_REVIEWER");
        var r=submit(owner,ready(owner,"药材和经络医学原理讲解"));String ops=task(r,"OPERATIONS");claim(operator,ops);risk(operator,r,"GENERAL",200);decide(operator,ops,"APPROVED",200);
        String task=refer(operator,owner,r).path("taskId").asText();call(as(outsider,get("/api/v1/reviews/"+task)),403);
        String domain=authorize(reviewer,task);confirm(reviewer,task,List.of(domain));claim(reviewer,task);decide(reviewer,task,"APPROVED",200);
        var approved=current(owner,r);assertThat(approved.path("professionalState").asText()).isEqualTo("APPROVED");assertThat(approved.path("publicationState").asText()).isEqualTo("DRAFT");
        var reuse=refer(operator,owner,r);assertThat(reuse.path("reused").asBoolean()).isTrue();assertThat(reuse.path("taskId").asText()).isEqualTo(task);
        publish(operator,current(owner,r),200);
        db.update("UPDATE professional_authorizations SET status='REVOKED',lock_version=lock_version+1 WHERE user_id=? AND operation='SCIENCE_REVIEW'",reviewer.id());
        publish(operator,current(owner,r),409);post(reviewer,"/api/v1/reviews/"+task+"/decisions",Map.of("lockVersion",detail(operator,ops).path("lockVersion").asInt(),"decision","APPROVED","note","Frozen version checked"),403);
    }
    @Test void conflictStaysBlockedUntilAdminCoordinatesIndependentScopedReview()throws Exception{
        var owner=user("CONTRIBUTOR");var operator=user("CONTENT_OPERATOR");var first=user("PROFESSIONAL_REVIEWER");var independent=user("PROFESSIONAL_REVIEWER");var admin=user("ADMIN");
        var r=submit(owner,ready(owner,"用药剂量与疾病诊疗"));String ops=task(r,"OPERATIONS");claim(operator,ops);risk(operator,r,"HIGH",200);decide(operator,ops,"APPROVED",200);String task=refer(operator,owner,r).path("taskId").asText();String domain=authorize(first,task);confirm(first,task,List.of(domain));claim(first,task);
        post(first,"/api/v1/reviews/"+task+"/decisions",Map.of("lockVersion",detail(first,task).path("lockVersion").asInt(),"decision","REJECTED","note","Same-theme conflict needs independent review","scienceOpinions",List.of(Map.of("domainId",domain,"outcome","CONFLICT","note","Conflicting evidence","evidence",List.of("Frozen original","Conflicting reference")))),200);
        var sc=call(as(admin,get("/api/v1/science/cases")),200).get(0);String path="/api/v1/science/cases/"+sc.path("id").asText()+"/coordinate";publish(operator,current(owner,r),409);
        post(admin,path,Map.of("lockVersion",sc.path("lockVersion").asInt(),"basis","Independent coordination only","assignments",List.of(Map.of("reviewerId",Long.toString(first.id()),"domainIds",List.of(domain)))),403);
        grant(admin,independent,domain);var assigned=post(admin,path,Map.of("lockVersion",sc.path("lockVersion").asInt(),"basis","Independent qualified review","assignments",List.of(Map.of("reviewerId",Long.toString(independent.id()),"domainIds",List.of(domain)))),200);
        String independentTask=assigned.path("tasks").get(0).path("id").asText();claim(independent,independentTask);decide(independent,independentTask,"APPROVED",200);
        assertThat(db.queryForList("SELECT status FROM review_tasks WHERE science_case_id=?",String.class,sc.path("id").asLong())).containsOnly("APPROVED");
        assertThat(db.queryForObject("SELECT status FROM science_cases WHERE id=?",String.class,sc.path("id").asLong())).isEqualTo("RESOLVED");
        assertThat(current(owner,r).path("publicationState").asText()).isEqualTo("DRAFT");publish(operator,current(owner,r),200);
    }
}
