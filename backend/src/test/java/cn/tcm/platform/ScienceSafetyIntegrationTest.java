package cn.tcm.platform;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

class ScienceSafetyIntegrationTest extends ScienceWorkflowFixtures {
    @Test void medicalTakedownRequiresScopedIndependentDecisionAndRechecksAuthorizationBeforeRestore()throws Exception{
        var owner=user("CONTRIBUTOR");var operator=user("CONTENT_OPERATOR");var expert=user("PROFESSIONAL_REVIEWER");var admin=user("ADMIN");var r=publish(operator,approvedLow(owner,operator),200);r=takedown(operator,r,"MEDICAL");
        var sc=post(owner,"/api/v1/science/takedowns/"+r.path("currentTakedownEventId").asText()+"/reviews",Map.of("reason","Independent safety check","evidence",List.of("Updated safety evidence")),200);String task=sc.path("tasks").get(0).path("id").asText();
        post(operator,"/api/v1/reviews/"+task+"/claim",Map.of("lockVersion",0),403);post(admin,"/api/v1/reviews/"+task+"/claim",Map.of("lockVersion",0),403);
        String domain=authorize(expert,task);confirm(expert,task,List.of(domain));claim(expert,task);
        post(expert,"/api/v1/reviews/"+task+"/decisions",Map.of("lockVersion",detail(expert,task).path("lockVersion").asInt(),"decision","APPROVED","note","Safety evidence verified for frozen version","scienceCaseOutcome","RESTORE_ALLOWED","scienceOpinions",List.of(Map.of("domainId",domain,"outcome","APPROVED","note","No identified safety issue","evidence",List.of("Specific safety reference")))),200);
        assertThat(current(owner,r).path("publicationState").asText()).isEqualTo("SUSPENDED");
        db.update("UPDATE professional_authorizations SET lock_version=lock_version+1 WHERE user_id=?",expert.id());
        post(operator,"/api/v1/science/resources/"+r.path("id").asText()+"/restore",Map.of("revisionId",r.path("revisionId").asText(),"lockVersion",current(owner,r).path("lockVersion").asInt()),409);
    }
    @Test void ordinaryTakedownDoesNotChangeSourceAndExplicitSharedFailureBlocksOnlySelectedVersion()throws Exception{
        var owner=user("CONTRIBUTOR");var operator=user("CONTENT_OPERATOR");var r=publish(operator,approvedLow(owner,operator),200);
        long source=db.queryForObject("SELECT COALESCE(MAX(id),0) FROM source_documents",Long.class);long approved=db.queryForObject("SELECT COUNT(*) FROM source_documents WHERE review_state='APPROVED'",Long.class);
        var second=post(owner,"/api/v1/science/resources",input(r.path("fileId").asText()),200);post(owner,"/api/v1/science/resources/"+second.path("id").asText()+"/process",Map.of(),200);second=submit(owner,current(owner,second));String task=task(second,"OPERATIONS");claim(operator,task);risk(operator,second,"LOW",200);decide(operator,task,"APPROVED",200);second=publish(operator,current(owner,second),200);
        r=takedown(operator,r,"OPERATIONS");assertThat(current(owner,second).path("publicationState").asText()).isEqualTo("PUBLISHED");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM source_documents WHERE review_state='APPROVED'",Long.class)).isEqualTo(approved);assertThat(db.queryForObject("SELECT COALESCE(MAX(id),0) FROM source_documents",Long.class)).isEqualTo(source);
        post(operator,"/api/v1/science/resources/"+r.path("id").asText()+"/shared-risks",Map.of("revisionId",r.path("revisionId").asText(),"reason","Shared use authorization withdrawn","basis","Explicit revocation proof","category","COPYRIGHT","sourceDocumentIds",List.of(),"scienceRevisionIds",List.of(second.path("revisionId").asText())),200);
        assertThat(current(owner,second).path("publicationState").asText()).isEqualTo("SUSPENDED");assertThat(db.queryForObject("SELECT COUNT(*) FROM file_risk_impacts WHERE science_revision_id=?",Long.class,second.path("revisionId").asLong())).isEqualTo(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM source_documents WHERE review_state='APPROVED'",Long.class)).isEqualTo(approved);
    }
    @Test void catalogEditsAreAuditedWithoutReplacingContentAndMedicalTagsNeedNewRevision()throws Exception{
        var owner=user("CONTRIBUTOR");var operator=user("CONTENT_OPERATOR");var r=approvedLow(owner,operator);String path="/api/v1/science/resources/"+r.path("id").asText()+"/catalog";
        var body=new HashMap<String,Object>(Map.of("lockVersion",r.path("lockVersion").asInt(),"catalogKind","BOOK","sortOrder",10,"featured",true,"basis","Ordinary display configuration","nonMedicalTags",List.of("历史","文献")));
        var changed=call(as(operator,patch(path).contentType("application/json").content(json.writeValueAsBytes(body))),200);assertThat(changed.path("revisionId").asText()).isEqualTo(r.path("revisionId").asText());
        body.put("lockVersion",changed.path("lockVersion").asInt());body.put("nonMedicalTags",List.of("治疗用药剂量"));call(as(operator,patch(path).contentType("application/json").content(json.writeValueAsBytes(body))),409);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM sys_audit_logs WHERE action='SCIENCE_CATALOG_CONFIGURE' AND object_key=?",Long.class,r.path("id").asText())).isEqualTo(1);
    }
}
