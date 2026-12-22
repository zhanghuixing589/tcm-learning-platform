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
class CommunityRiskReviewIntegrationTest {
 @Test void heldCommentCannotPublishAcrossNewBlock() throws Exception {
  long owner=account("LEARNER"), author=account("LEARNER"), reviewer=account("COMMUNITY_MODERATOR");
  String postId=createPost(owner,"Safe parent").path("id").asText();
  policy("HOLD","ORDINARY");
  var comment=command(author,"posts/"+postId+"/comments",Map.of("body","fixture review phrase"),201);
  String evaluation=comment.path("riskEvaluationId").asText();
  var old=call(reviewer,get("/api/v1/community/governance/risks/"+evaluation),200);
  db.update("INSERT INTO user_blocks(blocker_id,blocked_id) VALUES(?,?)",owner,author);
  assertThat(call(reviewer,get("/api/v1/community/governance/risks/"+evaluation),200).path("canRelease").asBoolean()).isFalse();
  command(reviewer,"community/governance/risks/"+evaluation+"/decisions",decision(old,"RELEASE"),409);
  assertThat(db.queryForObject("SELECT published_revision_id FROM community_comments WHERE id=?",Long.class,comment.path("id").asText())).isNull();
 }
 @Autowired MockMvc mvc;@Autowired JdbcTemplate db;@Autowired ContentSupport sql;@Autowired ObjectMapper json;
 long account(String role){long id=sql.insert("INSERT INTO sys_users(username,password_hash,nickname) VALUES(?,'unused','G3 review fixture')","g3_review_"+UUID.randomUUID());db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code=?",id,role);return id;}
 JsonNode call(long actor,MockHttpServletRequestBuilder request,int expected)throws Exception{return json.readTree(mvc.perform(request.with(user(Long.toString(actor)))).andExpect(status().is(expected)).andReturn().getResponse().getContentAsByteArray()).path("data");}
 MockHttpServletRequestBuilder body(MockHttpServletRequestBuilder request,Object input)throws Exception{return request.contentType("application/json").content(json.writeValueAsBytes(input));}
 JsonNode command(long actor,String path,Object input,int expected)throws Exception{return call(actor,body(post("/api/v1/"+path).header("Idempotency-Key",UUID.randomUUID().toString()),input),expected);}
 void policy(String action,String review)throws Exception{policy(action,review,"fixture");}
 void policy(String action,String review,String ruleId)throws Exception{
  long admin=account("ADMIN");var rule=new HashMap<String,Object>();rule.put("id",ruleId);rule.put("enabled",true);rule.put("theme",review.equals("ORDINARY")?"ORDINARY":"MEDICAL_CLAIM");rule.put("targets",List.of("POST","COMMENT"));rule.put("field","BODY");rule.put("any",List.of("fixture review phrase"));rule.put("all",List.of());rule.put("exceptions",List.of());rule.put("action",action);rule.put("reviewClass",review);rule.put("message","Please wait for inspection");var h=call(admin,get("/api/v1/admin/community/governance-policy-head"),200);var p=command(admin,"admin/community/governance-policies",Map.of("config",Map.of("schemaVersion",1,"rules",List.of(rule)),"reason","Review fixture policy"),201);call(admin,body(put("/api/v1/admin/community/governance-policy-head").header("Idempotency-Key",UUID.randomUUID().toString()),Map.of("policyId",p.path("policyId").asText(),"lockVersion",h.path("lockVersion").asInt(),"reason","Activate review fixture")),200);
 }
 JsonNode createPost(long author,String text)throws Exception{String section=db.queryForObject("SELECT CAST(id AS CHAR) FROM community_sections WHERE code='purpose-discussion'",String.class);return command(author,"posts",Map.of("sectionId",section,"title","G3 review title","body",text),201);}
 Map<String,Object> decision(JsonNode detail,String outcome){return Map.of("lockVersion",detail.path("lockVersion").asInt(),"targetLockVersion",detail.path("targetLockVersion").asInt(),"outcome",outcome,"reason","Independent fixed-version inspection","conflictFree",true);}
 @Test void onlyAuthorAndQualifiedTaskReaderSeeCandidateAndIndependentOrdinaryReleasePublishesIt()throws Exception{
  policy("HOLD","ORDINARY");long author=account("COMMUNITY_MODERATOR"),other=account("LEARNER"),admin=account("ADMIN"),reviewer=account("COMMUNITY_MODERATOR");db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code='LEARNER'",author);var held=createPost(author,"fixture review phrase private original");String evaluation=held.path("riskEvaluationId").asText();var own=call(author,get("/api/v1/me/community/risk-evaluations/"+evaluation),200);assertThat(own.path("target").path("body").asText()).contains("private original");
  call(other,get("/api/v1/me/community/risk-evaluations/"+evaluation),404);call(admin,get("/api/v1/community/governance/risks/"+evaluation),403);
  var detail=call(reviewer,get("/api/v1/community/governance/risks/"+evaluation),200);command(author,"community/governance/risks/"+evaluation+"/decisions",decision(detail,"RELEASE"),403);command(reviewer,"community/governance/risks/"+evaluation+"/decisions",decision(detail,"RELEASE"),200);
  assertThat(call(other,get("/api/v1/posts/"+held.path("id").asText()),200).path("body").asText()).isEqualTo("fixture review phrase private original");assertThat(db.queryForObject("SELECT candidate_revision_id FROM content_resources WHERE id=?",Long.class,held.path("id").asText())).isNull();
 }
 @Test void medicalHoldNeverGetsOrdinaryReleaseAndWithdrawalAllowsNewVersionWithoutMutatingOriginal()throws Exception{
  policy("HOLD","PROFESSIONAL");long author=account("LEARNER"),reviewer=account("COMMUNITY_MODERATOR");var held=createPost(author,"fixture review phrase medical candidate");String evaluation=held.path("riskEvaluationId").asText();var detail=call(reviewer,get("/api/v1/community/governance/risks/"+evaluation),200);command(reviewer,"community/governance/risks/"+evaluation+"/decisions",decision(detail,"RELEASE"),409);
  var own=call(author,get("/api/v1/me/community/risk-evaluations/"+evaluation),200);command(author,"me/community/risk-evaluations/"+evaluation+"/withdrawals",Map.of("lockVersion",own.path("lockVersion").asInt(),"targetLockVersion",own.path("targetLockVersion").asInt(),"reason","Author explicitly withdraws"),200);
  var post=call(author,get("/api/v1/me/posts/"+held.path("id").asText()),200);var revised=command(author,"posts/"+held.path("id").asText()+"/revisions",Map.of("baseRevisionId",post.path("latestRevision").path("revisionId").asText(),"lockVersion",post.path("lockVersion").asInt(),"title","Safe replacement","body","Removed the flagged material"),201);assertThat(revised.path("submissionState").asText()).isEqualTo("PUBLISHED");assertThat(db.queryForObject("SELECT body FROM content_revisions WHERE id=?",String.class,held.path("revisionId").asText())).contains("medical candidate");
  command(reviewer,"community/governance/risks/"+evaluation+"/decisions",decision(detail,"RELEASE"),409);
 }
 @Test void returningCandidatePreservesSafeOldPublicVersion()throws Exception{
  long author=account("LEARNER"),reviewer=account("COMMUNITY_MODERATOR");var original=createPost(author,"Safe old public body");policy("HOLD","ORDINARY");var held=command(author,"posts/"+original.path("id").asText()+"/revisions",Map.of("baseRevisionId",original.path("revisionId").asText(),"lockVersion",0,"title","Held title","body","fixture review phrase replacement"),201);String evaluation=held.path("riskEvaluationId").asText();var detail=call(reviewer,get("/api/v1/community/governance/risks/"+evaluation),200);command(reviewer,"community/governance/risks/"+evaluation+"/decisions",decision(detail,"RETURN"),200);
  assertThat(call(author,get("/api/v1/posts/"+original.path("id").asText()),200).path("body").asText()).isEqualTo("Safe old public body");assertThat(db.queryForObject("SELECT revision_state FROM content_revisions WHERE id=?",String.class,held.path("revisionId").asText())).isEqualTo("REJECTED");
 }
 @Test void policyChangeRequiresExplicitRecheckAndDoesNotReleaseOldCandidateAutomatically()throws Exception{
  policy("HOLD","ORDINARY");long author=account("LEARNER"),reviewer=account("COMMUNITY_MODERATOR");var held=createPost(author,"fixture review phrase");String oldId=held.path("riskEvaluationId").asText();var old=call(reviewer,get("/api/v1/community/governance/risks/"+oldId),200);policy("WARN","ORDINARY");command(reviewer,"community/governance/risks/"+oldId+"/decisions",decision(old,"RELEASE"),409);
  var checked=command(reviewer,"community/governance/risks/"+oldId+"/rechecks",decision(old,"RECHECK"),201);assertThat(checked.path("id").asText()).isNotEqualTo(oldId);assertThat(checked.path("status").asText()).isEqualTo("HELD");assertThat(call(author,get("/api/v1/posts/"+held.path("id").asText()),404).isNull()).isTrue();command(reviewer,"community/governance/risks/"+oldId+"/decisions",decision(old,"RELEASE"),409);command(reviewer,"community/governance/risks/"+checked.path("id").asText()+"/decisions",decision(checked,"RELEASE"),200);call(author,get("/api/v1/posts/"+held.path("id").asText()),200);
 }
 @Test void recheckCannotClearHistoricalProfessionalHoldAndCommentCanBeResubmittedAsNewVersion()throws Exception{
  long author=account("LEARNER"),reviewer=account("COMMUNITY_MODERATOR");var parent=createPost(author,"Safe parent");policy("HOLD","PROFESSIONAL");var c=command(author,"posts/"+parent.path("id").asText()+"/comments",Map.of("body","fixture review phrase private comment"),201);String id=c.path("riskEvaluationId").asText();var old=call(reviewer,get("/api/v1/community/governance/risks/"+id),200);policy("WARN","ORDINARY");var checked=command(reviewer,"community/governance/risks/"+id+"/rechecks",decision(old,"RECHECK"),201);assertThat(checked.path("status").asText()).isEqualTo("WAITING_PROFESSIONAL");command(reviewer,"community/governance/risks/"+checked.path("id").asText()+"/decisions",decision(checked,"RELEASE"),409);
  var own=call(author,get("/api/v1/me/community/risk-evaluations/"+checked.path("id").asText()),200);command(author,"me/community/risk-evaluations/"+checked.path("id").asText()+"/withdrawals",Map.of("lockVersion",own.path("lockVersion").asInt(),"targetLockVersion",own.path("targetLockVersion").asInt(),"reason","Withdraw private comment"),200);var withdrawn=call(author,get("/api/v1/me/community/risk-evaluations/"+checked.path("id").asText()),200);
  var revised=command(author,"comments/"+c.path("id").asText()+"/revisions",Map.of("baseRevisionId",c.path("revisionId").asText(),"lockVersion",withdrawn.path("targetLockVersion").asInt(),"body","Safe newly submitted comment"),201);assertThat(revised.path("submissionState").asText()).isEqualTo("PUBLISHED");var list=call(author,get("/api/v1/posts/"+parent.path("id").asText()+"/comments"),200);assertThat(list.path("total").asInt()).isEqualTo(1);assertThat(list.toString()).contains("Safe newly submitted comment").doesNotContain("private comment");
 }
 @Test void articleSubmissionRecordsRiskButNeverReopensLegacyPublication()throws Exception{
  policy("HOLD","ORDINARY");long author=account("LEARNER"),reviewer=account("COMMUNITY_MODERATOR");
  db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE id=2",author);
  // Extend only this synthetic policy to ARTICLE.
  long policyId=db.queryForObject("SELECT policy_id FROM community_governance_policy_heads WHERE id=1",Long.class);
  var config=json.readTree(db.queryForObject("SELECT config FROM community_governance_policies WHERE id=?",String.class,policyId));
  ((com.fasterxml.jackson.databind.node.ArrayNode)config.path("rules").get(0).path("targets")).add("ARTICLE");
  long admin=account("ADMIN");var next=command(admin,"admin/community/governance-policies",Map.of("config",config,"reason","Article coverage"),201);
  var head=call(admin,get("/api/v1/admin/community/governance-policy-head"),200);
  call(admin,body(put("/api/v1/admin/community/governance-policy-head").header("Idempotency-Key",UUID.randomUUID().toString()),Map.of("policyId",next.path("policyId").asText(),"lockVersion",head.path("lockVersion").asInt(),"reason","Activate article policy")),200);
  String section=db.queryForObject("SELECT CAST(id AS CHAR) FROM community_sections WHERE code='purpose-discussion'",String.class);
  var draft=command(author,"me/articles",Map.of("sectionId",section,"title","Article risk fixture","body","fixture review phrase article","sourceFormat","PLAIN_TEXT"),201);
  String resource=draft.path("id").asText();var submitted=command(author,"me/articles/"+resource+"/submit",Map.of("baseRevisionId",draft.path("revisionId").asText(),"lockVersion",draft.path("lockVersion").asInt()),200);
  assertThat(submitted.path("riskEvaluationId").asText()).matches("[1-9][0-9]*");
  String evaluation=submitted.path("riskEvaluationId").asText();var detail=call(reviewer,get("/api/v1/community/governance/risks/"+evaluation),200);
  assertThat(detail.path("canRelease").asBoolean()).isFalse();command(reviewer,"community/governance/risks/"+evaluation+"/decisions",decision(detail,"RELEASE"),409);
  command(reviewer,"community/governance/risks/"+evaluation+"/decisions",decision(detail,"RETURN"),200);
  assertThat(db.queryForObject("SELECT published_revision_id FROM content_resources WHERE id=?",Long.class,resource)).isNull();
  assertThat(db.queryForObject("SELECT status FROM review_tasks WHERE revision_id=?",String.class,draft.path("revisionId").asText())).isEqualTo("WITHDRAWN");
 }
 @Test void deletingHeldCommentClosesTaskAndRejectsLateRelease()throws Exception{
  long author=account("LEARNER"),reviewer=account("COMMUNITY_MODERATOR");var parent=createPost(author,"Public deletion fixture");policy("HOLD","ORDINARY");
  var comment=command(author,"posts/"+parent.path("id").asText()+"/comments",Map.of("body","fixture review phrase private"),201);String evaluation=comment.path("riskEvaluationId").asText();
  var old=call(reviewer,get("/api/v1/community/governance/risks/"+evaluation),200);
  call(author,delete("/api/v1/comments/"+comment.path("id").asText()).param("lockVersion",old.path("targetLockVersion").asText()),200);
  var closed=call(author,get("/api/v1/me/community/risk-evaluations/"+evaluation),200);assertThat(closed.path("status").asText()).isEqualTo("WITHDRAWN");assertThat(closed.path("canResubmit").asBoolean()).isFalse();
  command(reviewer,"community/governance/risks/"+evaluation+"/decisions",decision(old,"RELEASE"),409);
 }
 @Test void warningCanLinkExistingFixedVersionWithoutInventingReportAndRecusalBlocksLaterActions()throws Exception{
  policy("WARN","ORDINARY");long author=account("LEARNER"),reviewer=account("COMMUNITY_MODERATOR");var warned=createPost(author,"fixture review phrase public warning");String id=warned.path("riskEvaluationId").asText();var detail=call(reviewer,get("/api/v1/community/governance/risks/"+id),200);
  var linked=command(reviewer,"community/governance/risks/"+id+"/decisions",decision(detail,"OPEN_CASE"),200);assertThat(linked.path("status").asText()).isEqualTo("LINKED_CASE");assertThat(db.queryForObject("SELECT COUNT(*) FROM community_reports WHERE case_id=?",Integer.class,linked.path("caseId").asText())).isZero();
  policy("HOLD","ORDINARY");var held=createPost(author,"fixture review phrase candidate");String candidate=held.path("riskEvaluationId").asText();var first=call(reviewer,get("/api/v1/community/governance/risks/"+candidate),200);var recused=command(reviewer,"community/governance/risks/"+candidate+"/decisions",decision(first,"RECUSE"),200);command(reviewer,"community/governance/risks/"+candidate+"/decisions",decision(recused,"RETURN"),403);
 }
 @Test void currentAuthorQualificationAndSectionStateAreRecheckedBeforePublication()throws Exception{
  policy("HOLD","ORDINARY");long author=account("LEARNER"),reviewer=account("COMMUNITY_MODERATOR");var held=createPost(author,"fixture review phrase stale qualification");String id=held.path("riskEvaluationId").asText();var detail=call(reviewer,get("/api/v1/community/governance/risks/"+id),200);db.update("DELETE FROM sys_user_roles WHERE user_id=?",author);command(reviewer,"community/governance/risks/"+id+"/decisions",decision(detail,"RELEASE"),409);assertThat(db.queryForObject("SELECT published_revision_id FROM content_resources WHERE id=?",Long.class,held.path("id").asText())).isNull();
  db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code='LEARNER'",author);db.update("UPDATE community_sections SET active=0 WHERE code='purpose-discussion'");command(reviewer,"community/governance/risks/"+id+"/decisions",decision(detail,"RELEASE"),409);
 }
 @Test void eventHistoryIsPaginatedAndNeverTruncatedSilently()throws Exception{
  policy("HOLD","ORDINARY");long author=account("LEARNER");var held=createPost(author,"fixture review phrase paginated history");String id=held.path("riskEvaluationId").asText();for(int n=0;n<24;n++)db.update("INSERT INTO community_risk_events(evaluation_id,actor_id,event_type,reason,payload) VALUES(?,?,'TEST_HISTORY','Synthetic event',JSON_OBJECT())",id,author);
  var first=call(author,get("/api/v1/me/community/risk-evaluations/"+id),200);var second=call(author,get("/api/v1/me/community/risk-evaluations/"+id).param("eventPage","2"),200);assertThat(first.path("events").path("total").asInt()).isEqualTo(25);assertThat(first.path("events").path("items").size()).isEqualTo(20);assertThat(second.path("events").path("items").size()).isEqualTo(5);
 }
 @Test void normalizedRuleIdStillRetainsExactRuleSnapshot()throws Exception{
  policy("HOLD","ORDINARY"," fixture ");long author=account("LEARNER");var held=createPost(author,"fixture review phrase normalized rule");
  assertThat(db.queryForObject("SELECT JSON_UNQUOTE(JSON_EXTRACT(rule_snapshot,'$.id')) FROM community_rule_hits WHERE evaluation_id=?",String.class,held.path("riskEvaluationId").asText())).isEqualTo(" fixture ");
  long reviewer=account("COMMUNITY_MODERATOR");var detail=call(reviewer,get("/api/v1/community/governance/risks/"+held.path("riskEvaluationId").asText()),200);assertThat(detail.path("ruleHits").get(0).path("rule").path("id").asText()).isEqualTo(" fixture ");assertThat(call(author,get("/api/v1/me/community/risk-evaluations/"+held.path("riskEvaluationId").asText()),200).has("ruleHits")).isFalse();
 }
 @Test void ordinaryReleaseCannotBypassIndependentResourceRestriction()throws Exception{
  long author=account("LEARNER"),reporter=account("LEARNER"),reviewer=account("COMMUNITY_MODERATOR");var old=createPost(author,"Safe previous public version");policy("HOLD","ORDINARY");
  var held=command(author,"posts/"+old.path("id").asText()+"/revisions",Map.of("baseRevisionId",old.path("revisionId").asText(),"lockVersion",0,"title","Pending replacement","body","fixture review phrase restricted candidate"),201);
  var report=command(reporter,"community/reports",Map.of("targetKind","RESOURCE","targetId",old.path("id").asText(),"observedRevisionId",old.path("revisionId").asText(),"reasonCode","OTHER","description","Synthetic independent restriction"),201);
  command(reviewer,"community/governance/cases/"+report.path("caseId").asText()+"/decisions",Map.ofEntries(Map.entry("lockVersion",0),Map.entry("action","HIDE"),Map.entry("scope","RESOURCE"),Map.entry("riskAssessment","ORDINARY"),Map.entry("riskReason","Ordinary inspected"),Map.entry("reasonCode","OTHER"),Map.entry("publicSummary","Resource explicitly restricted"),Map.entry("reasonText","Independent case facts"),Map.entry("policyBasis","Synthetic rule"),Map.entry("conflictFree",true)),201);
  String id=held.path("riskEvaluationId").asText();var detail=call(reviewer,get("/api/v1/community/governance/risks/"+id),200);command(reviewer,"community/governance/risks/"+id+"/decisions",decision(detail,"RELEASE"),409);
  assertThat(db.queryForObject("SELECT published_revision_id FROM content_resources WHERE id=?",Long.class,old.path("id").asText())).isEqualTo(old.path("revisionId").asLong());assertThat(db.queryForObject("SELECT revision_state FROM content_revisions WHERE id=?",String.class,held.path("revisionId").asText())).isEqualTo("IN_REVIEW");
 }
 @Test void heldMentionsWaitForPublicRelease()throws Exception{
  long author=account("LEARNER"),mentioned=account("LEARNER"),reviewer=account("COMMUNITY_MODERATOR");
  var parent=createPost(author,"Safe parent for mention");
  db.update("UPDATE sys_users SET nickname='Fixture' WHERE id=?",mentioned);
  policy("HOLD","ORDINARY");
  var mark=Map.of("userId",""+mentioned,"start",0,"end",8);
  var comment=command(author,"posts/"+parent.path("id").asText()+"/comments",
    Map.of("body","@Fixture fixture review phrase","mentions",java.util.List.of(mark)),201);
  String query="SELECT COUNT(*) FROM user_notifications WHERE user_id=? AND kind='MENTION'";
  assertThat(db.queryForObject(query,Integer.class,mentioned)).isZero();
  String id=comment.path("riskEvaluationId").asText();
  var detail=call(reviewer,get("/api/v1/community/governance/risks/"+id),200);
  command(reviewer,"community/governance/risks/"+id+"/decisions",decision(detail,"RELEASE"),200);
  assertThat(db.queryForObject(query,Integer.class,mentioned)).isOne();
 }
 @Test void deletedReplyTargetPreventsPublishingHeldReply()throws Exception{
  long author=account("LEARNER"),reviewer=account("COMMUNITY_MODERATOR");var post=createPost(author,"Safe parent for reply");var root=command(author,"posts/"+post.path("id").asText()+"/comments",Map.of("body","Safe root"),201);policy("HOLD","ORDINARY");
  var reply=command(author,"posts/"+post.path("id").asText()+"/comments",Map.of("body","fixture review phrase reply","rootCommentId",root.path("id").asText(),"replyToCommentId",root.path("id").asText()),201);
  String id=reply.path("riskEvaluationId").asText();var detail=call(reviewer,get("/api/v1/community/governance/risks/"+id),200);call(author,delete("/api/v1/comments/"+root.path("id").asText()).param("lockVersion",root.path("lockVersion").asText()),200);command(reviewer,"community/governance/risks/"+id+"/decisions",decision(detail,"RELEASE"),409);assertThat(db.queryForObject("SELECT public_floor FROM community_comments WHERE id=?",Integer.class,reply.path("id").asText())).isZero();
 }
 @Test void acknowledgedWarningsRemainFindableWithoutAddingUnmatchedSubmissionsToQueue()throws Exception{
  policy("WARN","ORDINARY");long author=account("LEARNER"),reviewer=account("COMMUNITY_MODERATOR");var warning=createPost(author,"fixture review phrase resolved warning");var safe=createPost(author,"Unmatched safe body");String id=warning.path("riskEvaluationId").asText();var detail=call(reviewer,get("/api/v1/community/governance/risks/"+id),200);command(reviewer,"community/governance/risks/"+id+"/decisions",decision(detail,"ACKNOWLEDGE"),200);
  var queue=call(reviewer,get("/api/v1/community/governance/risks").param("status","NO_ACTION").param("pageSize","100"),200);var ids=java.util.stream.StreamSupport.stream(queue.path("items").spliterator(),false).map(item->item.path("id").asText()).toList();assertThat(ids).contains(id).doesNotContain(safe.path("riskEvaluationId").asText());
 }
}
