package cn.tcm.platform;

import cn.tcm.platform.content.ContentSupport;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties={"tcm.jobs.enabled=false","tcm.governance.reminders-enabled=false"}) @AutoConfigureMockMvc @Transactional
class CommunityRiskSubmissionIntegrationTest {
 @Autowired MockMvc mvc;@Autowired JdbcTemplate db;@Autowired ContentSupport sql;@Autowired ObjectMapper json;
 long account(String role){long id=sql.insert("INSERT INTO sys_users(username,password_hash,nickname) VALUES(?,'unused','G3 submission fixture')","g3_submit_"+UUID.randomUUID());db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code=?",id,role);return id;}
 JsonNode call(long actor,MockHttpServletRequestBuilder request,int expected)throws Exception{return json.readTree(mvc.perform(request.with(user(Long.toString(actor)))).andExpect(status().is(expected)).andReturn().getResponse().getContentAsByteArray()).path("data");}
 MockHttpServletRequestBuilder body(MockHttpServletRequestBuilder request,Object input)throws Exception{return request.contentType("application/json").content(json.writeValueAsBytes(input));}
 JsonNode command(long actor,String path,Object input,int expected)throws Exception{return call(actor,body(post("/api/v1/"+path).header("Idempotency-Key",UUID.randomUUID().toString()),input),expected);}
 String section(){return db.queryForObject("SELECT CAST(id AS CHAR) FROM community_sections WHERE code='purpose-discussion'",String.class);}
 JsonNode publish(long actor,String content)throws Exception{return command(actor,"posts",Map.of("sectionId",section(),"title","G3 fixed title","body",content,"sourceFormat","MARKDOWN"),201);}
 void policy(String action,String review)throws Exception{
  long admin=account("ADMIN");var rule=new HashMap<String,Object>();rule.put("id","fixture");rule.put("enabled",true);rule.put("theme",review.equals("ORDINARY")?"ORDINARY":"MEDICAL_CLAIM");rule.put("targets",List.of("POST","COMMENT","ARTICLE"));rule.put("field","BODY");rule.put("any",List.of("fixture risk phrase"));rule.put("all",List.of());rule.put("exceptions",List.of("quoted rebuttal"));rule.put("action",action);rule.put("reviewClass",review);rule.put("message","Submitted material requires inspection");
  var head=call(admin,get("/api/v1/admin/community/governance-policy-head"),200);var p=command(admin,"admin/community/governance-policies",Map.of("config",Map.of("schemaVersion",1,"rules",List.of(rule)),"reason","Submission fixture policy"),201);
  call(admin,body(put("/api/v1/admin/community/governance-policy-head").header("Idempotency-Key",UUID.randomUUID().toString()),Map.of("policyId",p.path("policyId").asText(),"lockVersion",head.path("lockVersion").asInt(),"reason","Activate submission fixture")),200);
 }
 @Test void firstPostHoldIsPrivateFrozenAndReplayDoesNotCreateAnotherVersion()throws Exception{
  policy("HOLD","ORDINARY");long author=account("LEARNER"),other=account("LEARNER");String key=UUID.randomUUID().toString();var input=Map.of("sectionId",section(),"title","G3 private title","body","fixture risk phrase");
  var first=call(author,body(post("/api/v1/posts").header("Idempotency-Key",key),input),201);var replay=call(author,body(post("/api/v1/posts").header("Idempotency-Key",key),input),201);
  assertThat(first.path("submissionState").asText()).isEqualTo("HELD");assertThat(replay.path("riskEvaluationId")).isEqualTo(first.path("riskEvaluationId"));String id=first.path("id").asText();
  call(other,get("/api/v1/posts/"+id),404);call(other,get("/api/v1/resources/"+id),404);call(other,get("/api/v1/me/posts/"+id),404);
  assertThat(call(author,get("/api/v1/me/posts/"+id),200).path("latestRevision").path("body").asText()).isEqualTo("fixture risk phrase");assertThat(db.queryForObject("SELECT COUNT(*) FROM content_revisions WHERE resource_id=?",Integer.class,id)).isEqualTo(1);
  assertThat(db.queryForObject("SELECT COUNT(*) FROM content_resources WHERE id=? AND published_revision_id IS NULL AND candidate_revision_id IS NOT NULL",Integer.class,id)).isEqualTo(1);
 }
 @Test void heldEditKeepsSafePublicVersionAndDoesNotOverwriteFrozenCandidate()throws Exception{
  long author=account("LEARNER"),other=account("LEARNER");var original=publish(author,"Safe original body");policy("HOLD","ORDINARY");String id=original.path("id").asText();
  var held=command(author,"posts/"+id+"/revisions",Map.of("baseRevisionId",original.path("revisionId").asText(),"lockVersion",0,"title","Risky candidate title","body","fixture risk phrase"),201);
  assertThat(held.path("submissionState").asText()).isEqualTo("HELD");var publicPost=call(other,get("/api/v1/posts/"+id),200);assertThat(publicPost.path("body").asText()).isEqualTo("Safe original body");assertThat(publicPost.path("publishedAt")).isEqualTo(original.path("publishedAt"));
  var own=call(author,get("/api/v1/me/posts/"+id),200);command(author,"posts/"+id+"/revisions",Map.of("baseRevisionId",own.path("latestRevision").path("revisionId").asText(),"lockVersion",own.path("lockVersion").asInt(),"title","Cannot mutate held version","body","Another body"),409);
  assertThat(call(other,get("/api/v1/posts?type=POST"),200).toString()).doesNotContain("Risky candidate title");
 }
 @Test void firstHeldCommentHasNoPublicFloorWhileHeldEditKeepsOldComment()throws Exception{
  long author=account("LEARNER"),commenter=account("LEARNER"),other=account("LEARNER");var p=publish(author,"Safe parent");String id=p.path("id").asText();var c=command(commenter,"posts/"+id+"/comments",Map.of("body","Safe comment"),201);policy("HOLD","ORDINARY");
  var held=command(commenter,"posts/"+id+"/comments",Map.of("body","fixture risk phrase private floor"),201);assertThat(held.path("submissionState").asText()).isEqualTo("HELD");
  call(other,get("/api/v1/posts/"+id+"/comments?rootId="+held.path("id").asText()),404);
  var listing=call(other,get("/api/v1/posts/"+id+"/comments"),200);assertThat(listing.path("total").asInt()).isEqualTo(1);assertThat(listing.toString()).doesNotContain("private floor");
  var edited=command(commenter,"comments/"+c.path("id").asText()+"/revisions",Map.of("baseRevisionId",c.path("revisionId").asText(),"lockVersion",0,"body","fixture risk phrase edited comment"),201);assertThat(edited.path("submissionState").asText()).isEqualTo("HELD");assertThat(call(other,get("/api/v1/posts/"+id+"/comments"),200).toString()).contains("Safe comment").doesNotContain("edited comment");
 }
 @Test void warningAndExplicitExceptionRemainPublicWithoutViolationVerdict()throws Exception{
  long author=account("LEARNER"),other=account("LEARNER");policy("WARN","ORDINARY");var warn=publish(author,"fixture risk phrase");assertThat(warn.path("submissionState").asText()).isEqualTo("WARN");call(other,get("/api/v1/posts/"+warn.path("id").asText()),200);
  policy("HOLD","PROFESSIONAL");var excepted=publish(author,"quoted rebuttal of fixture risk phrase");assertThat(excepted.path("submissionState").asText()).isEqualTo("PUBLISHED");call(other,get("/api/v1/posts/"+excepted.path("id").asText()),200);
  var held=publish(author,"fixture risk phrase");assertThat(held.path("submissionState").asText()).isEqualTo("WAITING_PROFESSIONAL");call(other,get("/api/v1/posts/"+held.path("id").asText()),404);
 }
}
