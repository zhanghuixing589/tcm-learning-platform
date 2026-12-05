package cn.tcm.platform;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

class SciencePublicationIntegrationTest extends ScienceWorkflowFixtures {
    @Test void bibliographicPublicationDoesNotGrantOriginalReadingOrDownload()throws Exception{
        var owner=user("CONTRIBUTOR");var operator=user("CONTENT_OPERATOR");var reader=user("LEARNER");var first=ready(owner,"中医历史与文化人物介绍");
        var body=new HashMap<String,Object>(input(first.path("fileId").asText()));body.put("expectedRevisionId",first.path("revisionId").asText());body.put("rights",Map.of("licenseType","AUTHORIZED","copyrightSource","Verified bibliographic permission","authorizationScope","Public bibliographic display only","publicReadingAllowed",false,"publicDownloadAllowed",false));
        var r=post(owner,"/api/v1/science/resources/"+first.path("id").asText()+"/revisions",body,200);post(owner,"/api/v1/science/resources/"+r.path("id").asText()+"/process",Map.of(),200);r=submit(owner,current(owner,r));String task=task(r,"OPERATIONS");claim(operator,task);risk(operator,r,"LOW",200);decide(operator,task,"APPROVED",200);r=publish(operator,current(owner,r),200);String path="/api/v1/science/resources/"+r.path("id").asText();
        var visible=call(as(reader,get(path)),200);assertThat(visible.path("access").path("read").asBoolean()).isFalse();assertThat(visible.path("access").path("download").asBoolean()).isFalse();assertThat(visible.path("fileId").isNull()).isTrue();
        for(String suffix:List.of("/reader","/file","/reading-progress","/original-preview"))call(as(reader,get(path+suffix)),404);
        assertThat(call(as(reader,get("/api/v1/science/catalog").param("q",r.path("title").asText())),200).path("total").asInt()).isEqualTo(1);
    }
    @Test void unreviewedVersionCannotPublishAndPrivateResourceNeverEntersCatalog()throws Exception{
        var owner=user("CONTRIBUTOR");var operator=user("CONTENT_OPERATOR");var r=ready(owner,"中医历史与文化人物");String path="/api/v1/science/resources/"+r.path("id").asText();
        post(operator,path+"/publish",Map.of("revisionId",r.path("revisionId").asText(),"lockVersion",r.path("lockVersion").asInt()),409);
        var catalog=call(as(owner,get("/api/v1/science/catalog").param("q",r.path("title").asText())),200);assertThat(catalog.path("total").asInt()).isZero();
    }
    @Test void explicitPublicationIsIdempotentAndRejectedNewRevisionRetainsOldPublication()throws Exception{
        var owner=user("CONTRIBUTOR");var operator=user("CONTENT_OPERATOR");var reader=user("LEARNER");var r=approvedLow(owner,operator);var published=publish(operator,r,200);publish(operator,r,200);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM science_publication_events WHERE resource_id=? AND action='PUBLISH'",Long.class,r.path("id").asLong())).isEqualTo(1L);
        call(as(reader,get("/api/v1/science/resources/"+r.path("id").asText()+"/reader")),200);
        var input=new HashMap<String,Object>(input(upload(owner,"New substantive content "+UUID.randomUUID())));input.put("title","Unapproved new title");input.put("expectedRevisionId",r.path("revisionId").asText());
        var next=post(owner,"/api/v1/science/resources/"+r.path("id").asText()+"/revisions",input,200);var lease=process(owner,next);assertThat(jobs.completeDocument(lease,result(),null)).isTrue();next=submit(owner,current(owner,next));String task=task(next,"OPERATIONS");claim(operator,task);decide(operator,task,"REJECTED",200);
        var visible=call(as(reader,get("/api/v1/science/resources/"+r.path("id").asText())),200);assertThat(visible.path("revisionId").asText()).isEqualTo(r.path("revisionId").asText());assertThat(visible.path("publicationState").asText()).isEqualTo("PUBLISHED");
        call(as(reader,get("/api/v1/science/resources/"+r.path("id").asText()).param("revisionId",next.path("revisionId").asText())),404);
        publish(operator,next,409);
    }
    @Test void takedownNeedsIndependentReviewAndNeverRestoresAutomatically()throws Exception{
        var owner=user("CONTRIBUTOR");var operator=user("CONTENT_OPERATOR");var independent=user("CONTENT_OPERATOR");var reader=user("LEARNER");var r=publish(operator,approvedLow(owner,operator),200);r=takedown(operator,r,"OPERATIONS");String event=r.path("currentTakedownEventId").asText();
        call(as(reader,get("/api/v1/science/resources/"+r.path("id").asText())),404);
        var request=Map.of("reason","Please independently verify","evidence",List.of("New evidence A"));var sc=post(owner,"/api/v1/science/takedowns/"+event+"/reviews",request,200);post(owner,"/api/v1/science/takedowns/"+event+"/reviews",request,409);
        String task=sc.path("tasks").get(0).path("id").asText();post(operator,"/api/v1/reviews/"+task+"/claim",Map.of("lockVersion",0),403);claim(independent,task);
        post(independent,"/api/v1/reviews/"+task+"/decisions",Map.of("lockVersion",detail(independent,task).path("lockVersion").asInt(),"decision","APPROVED","note","Independent verification with evidence","scienceCaseOutcome","RESTORE_ALLOWED"),200);
        var allowed=current(owner,r);assertThat(allowed.path("publicationState").asText()).isEqualTo("SUSPENDED");var restored=post(independent,"/api/v1/science/resources/"+r.path("id").asText()+"/restore",Map.of("revisionId",r.path("revisionId").asText(),"lockVersion",allowed.path("lockVersion").asInt()),200);assertThat(restored.path("publicationState").asText()).isEqualTo("PUBLISHED");
        post(owner,"/api/v1/science/takedowns/"+event+"/reviews",Map.of("reason","Old event retry","evidence",List.of("New evidence B")),409);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM user_notifications WHERE science_resource_id=? AND kind IN ('SCIENCE_TAKEDOWN','SCIENCE_REVIEW_RESULT','SCIENCE_RESTORED')",Long.class,r.path("id").asLong())).isEqualTo(3L);
    }
    @Test void endedTakedownReviewRequiresNewEvidenceAndRevokedRightsCannotRestoreOldVersion()throws Exception{
        var owner=user("CONTRIBUTOR");var operator=user("CONTENT_OPERATOR");var other=user("CONTENT_OPERATOR");var r=publish(operator,approvedLow(owner,operator),200);
        var revoked=post(owner,"/api/v1/science/resources/"+r.path("id").asText()+"/rights-revocation",Map.of("revisionId",r.path("revisionId").asText(),"lockVersion",r.path("lockVersion").asInt(),"reason","Authorization withdrawn","basis","Original proof no longer permits public use"),200);String event=revoked.path("currentTakedownEventId").asText();String path="/api/v1/science/takedowns/"+event+"/reviews";
        var sc=post(owner,path,Map.of("reason","Please inspect","evidence",List.of("Proof A","Proof B")),200);String task=sc.path("tasks").get(0).path("id").asText();claim(other,task);post(other,"/api/v1/reviews/"+task+"/decisions",Map.of("lockVersion",detail(other,task).path("lockVersion").asInt(),"decision","REJECTED","note","Withdrawal remains valid","scienceCaseOutcome","UPHOLD"),200);
        post(owner,path,Map.of("reason","Same evidence again","evidence",List.of("Proof A")),409);var second=post(owner,path,Map.of("reason","New proof supplied","evidence",List.of("Proof C")),200);String task2=second.path("tasks").get(0).path("id").asText();claim(operator,task2);post(operator,"/api/v1/reviews/"+task2+"/decisions",Map.of("lockVersion",detail(operator,task2).path("lockVersion").asInt(),"decision","APPROVED","note","May restore only if rights remain valid","scienceCaseOutcome","RESTORE_ALLOWED"),200);
        post(operator,"/api/v1/science/resources/"+r.path("id").asText()+"/restore",Map.of("revisionId",r.path("revisionId").asText(),"lockVersion",current(owner,r).path("lockVersion").asInt()),409);
    }
}
