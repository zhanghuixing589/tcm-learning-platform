package cn.tcm.platform;

import cn.tcm.platform.content.ContentSupport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.boot.test.mock.mockito.SpyBean;
import cn.tcm.platform.community.application.GovernanceClock;
import cn.tcm.platform.community.application.CommunityGovernanceReminders;
import cn.tcm.platform.community.application.CommunityCaseLocks;
import cn.tcm.platform.community.infrastructure.CommunityWorkflowRepository;
import cn.tcm.platform.operations.infrastructure.NotificationRepository;
import org.springframework.transaction.PlatformTransactionManager;
import java.time.Instant;
import static org.mockito.Mockito.doReturn;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties={"tcm.jobs.enabled=false","tcm.governance.reminders-enabled=false"}) @AutoConfigureMockMvc @Transactional
class CommunityDecisionIntegrationTest {
 @Autowired MockMvc mvc; @Autowired JdbcTemplate db; @Autowired ContentSupport sql; @Autowired ObjectMapper json;
 @SpyBean GovernanceClock clock;
 @Autowired CommunityWorkflowRepository workflow;@Autowired CommunityCaseLocks caseLocks;@Autowired NotificationRepository notifications;@Autowired PlatformTransactionManager tx;
 long account(String role){long id=sql.insert("INSERT INTO sys_users(username,password_hash,nickname) VALUES(?,'unused','G2 test')","g2_"+UUID.randomUUID());db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code=?",id,role);return id;}
 JsonNode call(long actor,MockHttpServletRequestBuilder request,int expected)throws Exception{
  var permissions=db.queryForList("SELECT p.code FROM sys_permissions p JOIN sys_role_permissions rp ON rp.permission_id=p.id JOIN sys_user_roles ur ON ur.role_id=rp.role_id WHERE ur.user_id=?",String.class,actor).stream().map(SimpleGrantedAuthority::new).toList();
  return json.readTree(mvc.perform(request.with(user(Long.toString(actor)).authorities(permissions))).andExpect(status().is(expected)).andReturn().getResponse().getContentAsByteArray()).path("data");
 }
 MockHttpServletRequestBuilder body(MockHttpServletRequestBuilder r,Object v)throws Exception{return r.contentType("application/json").content(json.writeValueAsBytes(v));}
 JsonNode publish(long author)throws Exception{
  String section=db.queryForObject("SELECT CAST(id AS CHAR) FROM community_sections WHERE code='purpose-discussion'",String.class);
  return call(author,body(post("/api/v1/posts").header("Idempotency-Key",UUID.randomUUID().toString()),Map.of("sectionId",section,"title","G2 original","body","Public body")),201);
 }
 JsonNode report(long reporter,JsonNode p)throws Exception{return call(reporter,body(post("/api/v1/community/reports").header("Idempotency-Key",UUID.randomUUID().toString()),Map.of("targetKind","RESOURCE","targetId",p.path("id").asText(),"observedRevisionId",p.path("revisionId").asText(),"reasonCode","OTHER","description","Original evidence")),201);}
 Map<String,Object> decision(int version,String action,String scope){return Map.of("lockVersion",version,"action",action,"scope",scope,"riskAssessment","ORDINARY","riskReason","No medical or high sensitivity issue after manual inspection","reasonCode","OTHER","publicSummary","Result summary","reasonText","Internal evidence","policyBasis","Local rule v1","conflictFree",true);}
 JsonNode command(long actor,String path,Object input,int expected)throws Exception{return call(actor,body(post("/api/v1/"+path).header("Idempotency-Key",UUID.randomUUID().toString()),input),expected);}
 int version(String id){return db.queryForObject("SELECT lock_version FROM community_governance_cases WHERE id=?",Integer.class,id);}
 Map<String,Object> request(String id,String decision){return Map.of("lockVersion",version(id),"decisionId",decision,"reason","Please inspect original evidence","evidence","New evidence");}
 Map<String,Object> review(String id,String outcome){var input=new HashMap<String,Object>();input.put("caseLockVersion",version(id));input.put("lockVersion",0);input.put("outcome",outcome);input.put("adjustedAction","HIDE");input.put("adjustedScope","VERSION");input.put("publicSummary","Reviewed result");input.put("reasonText","Private review evidence");input.put("policyBasis","Rule v2");input.put("riskReason","Ordinary risk confirmed");input.put("basisCategory","NEW_EVIDENCE");input.put("conflictFree",true);return input;}
 record Fixture(long author,long reporter,long governor,String id,JsonNode post,JsonNode decision){}
 Fixture hidden()throws Exception{long a=account("LEARNER"),r=account("LEARNER"),g=account("COMMUNITY_MODERATOR");var p=publish(a);String id=report(r,p).path("caseId").asText();var d=command(g,"community/governance/cases/"+id+"/decisions",decision(0,"HIDE","VERSION"),201);return new Fixture(a,r,g,id,p,d);}
 @Test void hideIsAtomicVersionBoundAndNotifiedWithoutRewritingPublication()throws Exception{
  long author=account("LEARNER"),reporter=account("LEARNER"),governor=account("COMMUNITY_MODERATOR");var p=publish(author);var report=report(reporter,p);String caseId=report.path("caseId").asText();
  assertThat(call(reporter,get("/api/v1/search").param("type","POST").param("q","G2 original"),200).path("total").asLong()).isEqualTo(1);
  var d=call(governor,body(post("/api/v1/community/governance/cases/"+caseId+"/decisions").header("Idempotency-Key",UUID.randomUUID().toString()),decision(0,"HIDE","VERSION")),201);
  assertThat(call(reporter,get("/api/v1/search").param("type","POST").param("q","G2 original"),200).path("total").asLong()).isZero();
  assertThat(d.path("action").asText()).isEqualTo("HIDE");assertThat(d.path("appealDeadline").isTextual()).isTrue();
  call(reporter,get("/api/v1/posts/"+p.path("id").asText()),404);call(reporter,get("/api/v1/resources/"+p.path("id").asText()),404);
  assertThat(db.queryForObject("SELECT visibility_status FROM content_resources WHERE id=?",String.class,p.path("id").asText())).isEqualTo("PUBLISHED");
  assertThat(db.queryForObject("SELECT CAST(published_revision_id AS CHAR) FROM content_resources WHERE id=?",String.class,p.path("id").asText())).isEqualTo(p.path("revisionId").asText());
  assertThat(call(author,get("/api/v1/me/notifications"),200).path("total").asInt()).isEqualTo(1);
  var bound=db.queryForMap("SELECT author_notification_id,appeal_deadline FROM community_governance_decisions WHERE id=?",d.path("id").asText());
  var opened=call(author,org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/me/notifications/"+bound.get("author_notification_id")+"/read"),200);
  assertThat(java.time.Instant.parse(opened.path("appealDeadline").asText())).isEqualTo(java.time.Instant.parse(d.path("appealDeadline").asText()));
  assertThat(db.queryForMap("SELECT author_notification_id,appeal_deadline FROM community_governance_decisions WHERE id=?",d.path("id").asText())).isEqualTo(bound);
  var received=call(reporter,get("/api/v1/me/notifications"),200);
  assertThat(received.path("total").asInt()).isEqualTo(2);
  assertThat(received.path("items").get(0).path("kind").asText()).isEqualTo("COMMUNITY_REPORT_RESULT");
  assertThat(received.path("items").get(1).path("kind").asText()).isEqualTo("REPORT_SUBMITTED");
  var own=call(reporter,get("/api/v1/me/community/cases/"+caseId),200);assertThat(own.toString()).doesNotContain("Internal evidence","Public body");assertThat(own.path("canAppeal").asBoolean()).isFalse();
  var authorCase=call(author,get("/api/v1/me/community/cases/"+caseId),200);assertThat(authorCase.path("observedRevisionId").asText()).isEqualTo(p.path("revisionId").asText());assertThat(authorCase.path("target").path("body").asText()).isEqualTo("Public body");
 }
 @Test void adjustmentAllowsOneMoreRoundThenRevocationClosesChain()throws Exception{
  var f=hidden();String path="me/community/cases/"+f.id();
  command(f.reporter(),path+"/appeals",request(f.id(),f.decision().path("id").asText()),403);
  var appeal=command(f.author(),path+"/appeals",request(f.id(),f.decision().path("id").asText()),201);
  command(f.governor(),"community/governance/appeals/"+appeal.path("id").asText()+"/decisions",review(f.id(),"ADJUSTED"),403);
  long independent=account("COMMUNITY_MODERATOR");var adjusted=command(independent,"community/governance/appeals/"+appeal.path("id").asText()+"/decisions",review(f.id(),"ADJUSTED"),201);
  assertThat(call(f.author(),get("/api/v1/"+path),200).path("canAppeal").asBoolean()).isTrue();
  var second=command(f.author(),path+"/appeals",request(f.id(),adjusted.path("id").asText()),201);
  command(independent,"community/governance/appeals/"+second.path("id").asText()+"/decisions",review(f.id(),"REVOKED"),403);
  var revoked=command(account("COMMUNITY_MODERATOR"),"community/governance/appeals/"+second.path("id").asText()+"/decisions",review(f.id(),"REVOKED"),201);
  assertThat(revoked.path("action").asText()).isEqualTo("DISMISS_REPORT");call(f.reporter(),get("/api/v1/posts/"+f.post().path("id").asText()),200);
  var own=call(f.author(),get("/api/v1/"+path),200);assertThat(own.path("appealRounds").asInt()).isEqualTo(2);assertThat(own.path("normalChainClosed").asBoolean()).isTrue();assertThat(own.path("canAppeal").asBoolean()).isFalse();
  command(f.author(),path+"/appeals",request(f.id(),revoked.path("id").asText()),409);
  assertThat(db.queryForObject("SELECT COUNT(*) FROM community_governance_decisions WHERE case_id=?",Integer.class,f.id())).isEqualTo(3);
 }
 @Test void lateAcceptanceConsumesRoundOnlyOnceAndWindowIsExclusive()throws Exception{
  doReturn(Instant.parse("2026-12-05T15:59:00Z")).when(clock).now();var f=hidden();String path="me/community/cases/"+f.id(),decision=f.decision().path("id").asText();
  assertThat(f.decision().path("appealDeadline").asText()).startsWith("2026-12-12T16:00:00");
  doReturn(Instant.parse("2026-12-12T16:00:00Z")).when(clock).now();
  command(f.author(),path+"/appeals",request(f.id(),decision),409);var intake=command(f.author(),path+"/late-intakes",request(f.id(),decision),201);
  assertThat(call(f.author(),get("/api/v1/"+path),200).path("appealRounds").asInt()).isZero();
  command(f.author(),path+"/late-intakes",request(f.id(),decision),409);
  var input=Map.of("caseLockVersion",version(f.id()),"lockVersion",0,"outcome","ACCEPTED","publicSummary","Late materials accepted","reasonText","Delay justified","conflictFree",true);
  command(account("COMMUNITY_MODERATOR"),"community/governance/late-intakes/"+intake.path("id").asText()+"/decisions",input,200);
  assertThat(call(f.author(),get("/api/v1/"+path),200).path("appealRounds").asInt()).isEqualTo(1);
 }
 @Test void correctionsPreserveClosedChainAndPrivateStanding()throws Exception{
  var f=hidden();String path="me/community/cases/"+f.id();var appeal=command(f.author(),path+"/appeals",request(f.id(),f.decision().path("id").asText()),201);
  var upheld=command(account("COMMUNITY_MODERATOR"),"community/governance/appeals/"+appeal.path("id").asText()+"/decisions",review(f.id(),"UPHELD"),201);
  var correction=command(f.reporter(),path+"/corrections",request(f.id(),upheld.path("id").asText()),201);
  assertThat(correction.path("decisionId").asText()).isEqualTo(upheld.path("id").asText());
  long independent=account("COMMUNITY_MODERATOR");command(independent,"community/governance/corrections/"+correction.path("id").asText()+"/decisions",Map.of("caseLockVersion",version(f.id()),"lockVersion",0,"outcome","REOPEN","publicSummary","New evidence accepted","reasonText","Material change","conflictFree",true),200);
  command(independent,"community/governance/cases/"+f.id()+"/decisions",decision(version(f.id()),"DISMISS_REPORT","NONE"),201);
  assertThat(call(f.author(),get("/api/v1/"+path),200).path("normalChainClosed").asBoolean()).isTrue();assertThat(db.queryForObject("SELECT appeal_rounds FROM community_governance_cases WHERE id=?",Integer.class,f.id())).isEqualTo(1);
  assertThat(call(f.reporter(),get("/api/v1/"+path),200).path("corrections").path("items").get(0).path("decisionId").asText()).isEqualTo(upheld.path("id").asText());
  call(account("LEARNER"),get("/api/v1/"+path),404);
 }
 @Test void staleDecisionsRecusalsAndProfessionalReferralDoNotChangeVisibility()throws Exception{
  long author=account("LEARNER"),reporter=account("COMMUNITY_MODERATOR"),g=account("COMMUNITY_MODERATOR");var p=publish(author);String id=report(reporter,p).path("caseId").asText();
  command(reporter,"community/governance/cases/"+id+"/decisions",decision(0,"HIDE","VERSION"),403);
  command(g,"community/governance/cases/"+id+"/recusals",Map.of("lockVersion",0,"reason","Personal conflict"),200);
  command(g,"community/governance/cases/"+id+"/decisions",decision(1,"HIDE","VERSION"),403);
  long reviewer=account("COMMUNITY_MODERATOR");command(reviewer,"community/governance/cases/"+id+"/referrals",Map.of("lockVersion",1,"riskAssessment","PROFESSIONAL_REQUIRED","reason","Medical expertise required"),200);
  command(reviewer,"community/governance/cases/"+id+"/decisions",decision(2,"HIDE","VERSION"),409);
  call(author,get("/api/v1/posts/"+p.path("id").asText()),200);assertThat(db.queryForObject("SELECT COUNT(*) FROM community_governance_decisions WHERE case_id=?",Integer.class,id)).isZero();
 }
 @Test void multipleCaseRestrictionsAndDisabledAuthorSurviveRevocation()throws Exception{
  long author=account("LEARNER"),reporter=account("LEARNER"),g=account("COMMUNITY_MODERATOR");var p=publish(author);String old=report(reporter,p).path("caseId").asText(),resource=p.path("id").asText();
  var revised=command(author,"posts/"+resource+"/revisions",Map.of("baseRevisionId",p.path("revisionId").asText(),"lockVersion",0,"title","Revised","body","A new public version"),201);
  String current=report(reporter,revised).path("caseId").asText();
  var d1=command(g,"community/governance/cases/"+old+"/decisions",decision(0,"HIDE","RESOURCE"),201);var d2=command(g,"community/governance/cases/"+current+"/decisions",decision(0,"HIDE","VERSION"),201);
  command(author,"posts/"+resource+"/revisions",Map.of("baseRevisionId",revised.path("revisionId").asText(),"lockVersion",1,"title","Bypass","body","Cannot bypass"),409);
  var a1=command(author,"me/community/cases/"+old+"/appeals",request(old,d1.path("id").asText()),201);
  command(account("COMMUNITY_MODERATOR"),"community/governance/appeals/"+a1.path("id").asText()+"/decisions",review(old,"REVOKED"),201);call(reporter,get("/api/v1/posts/"+resource),404);
  var a2=command(author,"me/community/cases/"+current+"/appeals",request(current,d2.path("id").asText()),201);db.update("UPDATE sys_users SET status='DISABLED' WHERE id=?",author);
  command(account("COMMUNITY_MODERATOR"),"community/governance/appeals/"+a2.path("id").asText()+"/decisions",review(current,"REVOKED"),201);call(reporter,get("/api/v1/posts/"+resource),404);
  assertThat(db.queryForObject("SELECT COUNT(*) FROM community_content_restrictions WHERE active=1 AND resource_id=?",Integer.class,resource)).isZero();assertThat(db.queryForObject("SELECT status FROM sys_users WHERE id=?",String.class,author)).isEqualTo("DISABLED");
 }
 @Test void commentsHideTheirFixedVersionAndDisappearFromCountsAndInteractions()throws Exception{
  long author=account("LEARNER"),commenter=account("LEARNER"),reporter=account("LEARNER");var p=publish(author);String resource=p.path("id").asText();
  var comment=command(commenter,"posts/"+resource+"/comments",Map.of("body","Comment fixed version"),201);
  var r=command(reporter,"community/reports",Map.of("targetKind","COMMENT","targetId",comment.path("id").asText(),"observedRevisionId",comment.path("revisionId").asText(),"reasonCode","OTHER","description","Comment evidence"),201);String id=r.path("caseId").asText();
  command(account("COMMUNITY_MODERATOR"),"community/governance/cases/"+id+"/decisions",decision(0,"HIDE","VERSION"),201);
  assertThat(call(reporter,get("/api/v1/posts/"+resource),200).path("commentCount").asInt()).isZero();
  assertThat(call(reporter,get("/api/v1/posts/"+resource+"/comments"),200).toString()).doesNotContain("Comment fixed version");
  assertThat(call(commenter,get("/api/v1/me/community/cases/"+id),200).path("canAppeal").asBoolean()).isTrue();
 }
 @Test void firstDismissThenCorrectionHideGrantsFirstAppealAndPostDecisionReportsAreCorrections()throws Exception{
  long a=account("LEARNER"),r=account("LEARNER"),g=account("COMMUNITY_MODERATOR");var p=publish(a);String id=report(r,p).path("caseId").asText();command(g,"community/governance/cases/"+id+"/decisions",decision(0,"DISMISS_REPORT","NONE"),201);
  var extra=report(account("LEARNER"),p);assertThat(extra.path("caseId").asText()).isEqualTo(id);
  String correction=db.queryForObject("SELECT CAST(id AS CHAR) FROM community_correction_requests WHERE case_id=?",String.class,id);long independent=account("COMMUNITY_MODERATOR");
  command(independent,"community/governance/corrections/"+correction+"/decisions",Map.of("caseLockVersion",version(id),"lockVersion",0,"outcome","REOPEN","publicSummary","Evidence requires reopening","reasonText","Review evidence","conflictFree",true),200);
  command(independent,"community/governance/cases/"+id+"/decisions",decision(version(id),"HIDE","RESOURCE"),201);var own=call(a,get("/api/v1/me/community/cases/"+id),200);assertThat(own.path("canAppeal").asBoolean()).isTrue();assertThat(own.path("appealRounds").asInt()).isZero();
 }
 @Test void remindersRequireExplicitDeadlineAreIdempotentAndNeverAutoRestore()throws Exception{
  var f=hidden();var a=command(f.author(),"me/community/cases/"+f.id()+"/appeals",request(f.id(),f.decision().path("id").asText()),201);String aid=a.path("id").asText();long reviewer=account("COMMUNITY_MODERATOR");
  assertThat(a.path("reviewDueAt").isNull()).isTrue();var reminders=new CommunityGovernanceReminders(workflow,caseLocks,notifications,clock,tx);reminders.remind("community_appeals",Long.parseLong(aid),Long.parseLong(f.id()));
  assertThat(db.queryForObject("SELECT COUNT(*) FROM user_notifications WHERE user_id=?",Integer.class,reviewer)).isZero();
  db.update("UPDATE community_appeals SET review_due_at=UTC_TIMESTAMP(3)-INTERVAL 1 DAY,calendar_snapshot='2026-12-01,2026-12-02,2026-12-03' WHERE id=?",aid);
  reminders.remind("community_appeals",Long.parseLong(aid),Long.parseLong(f.id()));reminders.remind("community_appeals",Long.parseLong(aid),Long.parseLong(f.id()));
  var task=call(reviewer,get("/api/v1/me/notifications").param("subcategory","TASKS"),200).path("items").get(0);
  assertThat(task.path("relativePath").asText()).isEqualTo("/community/governance/cases/"+f.id());
  db.update("DELETE FROM sys_user_roles WHERE user_id=?",reviewer);
  var hidden=call(reviewer,get("/api/v1/me/notifications/"+task.path("id").asText()),200);
  assertThat(hidden.path("targetState").asText()).isEqualTo("UNAVAILABLE");
  assertThat(hidden.path("relativePath").isNull()).isTrue();
  assertThat(hidden.path("resourceId").isNull()).isTrue();
  assertThat(db.queryForObject("SELECT COUNT(*) FROM user_notifications WHERE user_id=?",Integer.class,reviewer)).isEqualTo(1);assertThat(db.queryForObject("SELECT status FROM community_appeals WHERE id=?",String.class,aid)).isEqualTo("PENDING");call(f.reporter(),get("/api/v1/posts/"+f.post().path("id").asText()),404);
 }
 @Test void missingEligibleReviewerKeepsPendingAndRecordsOneSignal()throws Exception{
  var f=hidden();var a=command(f.author(),"me/community/cases/"+f.id()+"/appeals",request(f.id(),f.decision().path("id").asText()),201);long aid=a.path("id").asLong(),cid=Long.parseLong(f.id());db.update("UPDATE community_appeals SET review_due_at=UTC_TIMESTAMP(3)-INTERVAL 1 DAY WHERE id=?",aid);
  for(long user:workflow.handlers(cid,f.author(),"community:appeal:review"))db.update("INSERT INTO community_case_recusals(case_id,user_id,reason,created_at) VALUES(?,?,'Fixture conflict',UTC_TIMESTAMP(3))",cid,user);
  var reminders=new CommunityGovernanceReminders(workflow,caseLocks,notifications,clock,tx);reminders.remind("community_appeals",aid,cid);reminders.remind("community_appeals",aid,cid);
  assertThat(db.queryForObject("SELECT COUNT(*) FROM community_governance_events WHERE case_id=? AND event_type='NO_ELIGIBLE_REVIEWER'",Integer.class,cid)).isEqualTo(1);assertThat(db.queryForObject("SELECT status FROM community_appeals WHERE id=?",String.class,aid)).isEqualTo("PENDING");
 }
}
