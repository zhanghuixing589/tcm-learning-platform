package cn.tcm.platform;

import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.community.application.CommunityCircleEvaluation;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Own UUID schema: never adds fixtures to the user's cleaned development database. */
@SpringBootTest(properties={"tcm.jobs.enabled=false","tcm.governance.reminders-enabled=false","tcm.circles.scheduler-enabled=false","spring.datasource.hikari.maximum-pool-size=3"})
@AutoConfigureMockMvc
@org.springframework.context.annotation.Import(CommunityCircleIntegrationTest.ClockConfig.class)
@org.springframework.test.annotation.DirtiesContext(classMode=org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
class CommunityCircleIntegrationTest {
 static class AdjustableClock extends java.time.Clock {
  java.time.Instant now=java.time.Instant.now();
  public java.time.ZoneId getZone(){return java.time.ZoneOffset.UTC;}
  public java.time.Clock withZone(java.time.ZoneId zone){return java.time.Clock.fixed(now,zone);}
  public java.time.Instant instant(){return now;}
 }
 @org.springframework.boot.test.context.TestConfiguration static class ClockConfig {
  @org.springframework.context.annotation.Bean @org.springframework.context.annotation.Primary AdjustableClock circleTestClock(){return new AdjustableClock();}
 }
 static final String SCHEMA="g4_test_"+UUID.randomUUID().toString().replace("-","");
 static String server;
 @DynamicPropertySource static void database(DynamicPropertyRegistry r)throws Exception{
  var state=new ObjectMapper().readTree(Path.of("../runtime/dev-mysql.json").toFile());
  Path root=Path.of("../runtime").toRealPath();assertThat(Path.of(state.path("scratch").asText()).toRealPath().startsWith(root)).isTrue();
  server="jdbc:mysql://127.0.0.1:"+state.path("port").asInt()+"/";
  try(var c=DriverManager.getConnection(server,"root","");var s=c.createStatement()){s.execute("CREATE DATABASE `"+SCHEMA+"` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");}
  r.add("spring.datasource.url",()->server+SCHEMA+"?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&characterEncoding=UTF-8");r.add("spring.datasource.username",()->"root");r.add("spring.datasource.password",()->"");
 }
 @AfterAll static void cleanup()throws Exception{if(server!=null)try(var c=DriverManager.getConnection(server,"root","");var s=c.createStatement()){s.execute("DROP DATABASE `"+SCHEMA+"`");}}
 @Autowired MockMvc mvc;@Autowired JdbcTemplate db;@Autowired ContentSupport sql;@Autowired ObjectMapper json;
 @Autowired CommunityCircleEvaluation evaluation;
 @Autowired java.time.Clock clock;
 @BeforeEach void freezeClock(){((AdjustableClock)clock).now=java.time.Instant.now();}
 @Autowired cn.tcm.platform.identity.application.IdentityService identity;
 long actor(String role,boolean old){long id=sql.insert("INSERT INTO sys_users(username,password_hash,nickname,created_at) VALUES(?,'unused','G4 own schema fixture',UTC_TIMESTAMP(3)-INTERVAL ? DAY)","g4_"+UUID.randomUUID(),old?8:0);db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code=?",id,role);return id;}
 JsonNode call(long actor,MockHttpServletRequestBuilder request,int expected)throws Exception{return json.readTree(mvc.perform(request.with(user(Long.toString(actor)))).andExpect(status().is(expected)).andReturn().getResponse().getContentAsByteArray()).path("data");}
 MockHttpServletRequestBuilder body(MockHttpServletRequestBuilder r,Object value)throws Exception{return r.contentType("application/json").content(json.writeValueAsBytes(value));}
 JsonNode cmd(long actor,String path,Object input,int expected)throws Exception{return call(actor,body(post("/api/v1/"+path).header("Idempotency-Key",UUID.randomUUID().toString()),input),expected);}
 String section(){return db.queryForObject("SELECT CAST(id AS CHAR) FROM community_sections WHERE code='purpose-discussion'",String.class);}
 JsonNode publish(long actor,String circle)throws Exception{var input=new HashMap<String,Object>();input.put("sectionId",section());input.put("title","Circle test");input.put("body","Ordinary learning discussion");if(circle!=null)input.put("circleId",circle);return cmd(actor,"posts",input,201);}
 long eligible()throws Exception{long actor=actor("LEARNER",true);for(int i=0;i<3;i++)publish(actor,null);return actor;}
 Map<String,Object> application(String name){return Map.of("name",name,"description","Learning group","rulesText","Respect other members","theme","Study together");}
 String circle(long owner)throws Exception{return cmd(owner,"community/circle-applications",application("Test "+UUID.randomUUID()),201).path("circleId").asText();}
 void due(String circle){db.update("UPDATE community_circles SET deadline=? WHERE id=?",java.time.LocalDateTime.ofInstant(clock.instant().minusSeconds(1),java.time.ZoneOffset.UTC),circle);}
 long fixturePost(long author,String circle){long resource=sql.insert("INSERT INTO content_resources(resource_type,owner_id) VALUES('POST',?)",author);long revision=sql.insert("INSERT INTO content_revisions(resource_id,version_no,title,body,revision_state,created_by,approved_at) VALUES(?,1,'Statistics fixture','Fixed body','APPROVED',?,UTC_TIMESTAMP(3))",resource,author);db.update("UPDATE content_resources SET published_revision_id=?,visibility_status='PUBLISHED',published_at=UTC_TIMESTAMP(3) WHERE id=?",revision,resource);db.update("INSERT INTO community_post_profiles(resource_id,section_id,circle_id) VALUES(?,?,?)",resource,section(),circle);return resource;}
 @Test void eligibilityAndDirectCreationKeepFivePurposesAndEnforceOneSlot()throws Exception{
  long recent=actor("LEARNER",false);assertThat(call(recent,get("/api/v1/me/community/circle-eligibility"),200).path("eligible").asBoolean()).isFalse();
  long owner=eligible();assertThat(call(owner,get("/api/v1/me/community/circle-eligibility"),200).path("eligible").asBoolean()).isTrue();
  var app=cmd(owner,"community/circle-applications",application("Circle "+UUID.randomUUID()),201);assertThat(app.path("status").asText()).isEqualTo("APPROVED");String circle=app.path("circleId").asText();
  var detail=call(owner,get("/api/v1/community/circles/"+circle),200);assertThat(detail.path("lifecycle").asText()).isEqualTo("OBSERVING");assertThat(detail.path("joined").asBoolean()).isTrue();
  cmd(owner,"community/circle-applications",application("Another "+UUID.randomUUID()),409);assertThat(db.queryForObject("SELECT COUNT(*) FROM community_sections WHERE section_kind='PURPOSE'",Long.class)).isEqualTo(5);
 }
 @Test void specialApplicationsStayPrivateAndCannotBeOrdinarilyApproved()throws Exception{
  long owner=eligible(),other=actor("LEARNER",true),governor=actor("COMMUNITY_MODERATOR",true);var input=new HashMap<String,Object>(application("Review "+UUID.randomUUID()));input.put("requiresSpecialReview",true);
  var app=cmd(owner,"community/circle-applications",input,201);assertThat(app.path("status").asText()).isEqualTo("WAITING_PROFESSIONAL");String id=app.path("id").asText();
  call(other,get("/api/v1/me/community/circle-applications/"+id),404);cmd(governor,"governance/circle-applications/"+id+"/decisions",Map.of("lockVersion",0,"decision","APPROVED","reason","ordinary cannot approve","conflictFree",true),409);
  cmd(owner,"community/circle-applications/"+id+"/withdraw",Map.of("lockVersion",0),200);assertThat(call(owner,get("/api/v1/me/community/circle-applications/"+id),200).path("status").asText()).isEqualTo("WITHDRAWN");
 }
 @Test void nonMembersCanPostButArchivedCircleCannotBeBypassedThroughPurpose()throws Exception{
  long owner=eligible(),other=actor("LEARNER",true);String circle=cmd(owner,"community/circle-applications",application("Archive "+UUID.randomUUID()),201).path("circleId").asText();
  var post=publish(other,circle);assertThat(post.path("id").asText()).isNotEmpty();
  var comment=cmd(other,"posts/"+post.path("id").asText()+"/comments",Map.of("body","Author may later delete this"),201);
  assertThat(call(other,get("/api/v1/community/circles/"+circle+"/posts"),200).path("total").asLong()).isEqualTo(1);
  db.update("UPDATE community_circles SET lifecycle='ARCHIVED',lock_version=lock_version+1 WHERE id=?",circle);
  cmd(other,"posts",Map.of("sectionId",section(),"circleId",circle,"title","Bypass","body","No bypass"),409);
  cmd(other,"posts/"+post.path("id").asText()+"/comments",Map.of("body","No bypass"),409);
  var own=call(other,get("/api/v1/me/posts/"+post.path("id").asText()),200);
  cmd(other,"posts/"+post.path("id").asText()+"/revisions",Map.of("baseRevisionId",post.path("revisionId").asText(),"lockVersion",own.path("lockVersion").asInt(),"title","Archived revision","body","Cannot edit around circle archive"),409);
  call(other,delete("/api/v1/comments/"+comment.path("id").asText()).param("lockVersion",Integer.toString(comment.path("lockVersion").asInt())),200);
  cmd(owner,"community/reports",Map.of("targetKind","RESOURCE","targetId",post.path("id").asText(),"observedRevisionId",post.path("revisionId").asText(),"reasonCode","OTHER","description","Archived content can still be reported"),201);
  call(other,get("/api/v1/posts/"+post.path("id").asText()),200);
 }
 @Test void observationExtendsOnceThenArchivesWithoutRepeatingNotice()throws Exception{
  long owner=eligible();String circle=circle(owner);due(circle);assertThat(evaluation.evaluate(Long.parseLong(circle))).isEqualTo("EXTENDED");assertThat(evaluation.evaluate(Long.parseLong(circle))).isEqualTo("NOT_DUE");
  assertThat(db.queryForObject("SELECT extension_count FROM community_circles WHERE id=?",Integer.class,circle)).isEqualTo(1);due(circle);assertThat(evaluation.evaluate(Long.parseLong(circle))).isEqualTo("ARCHIVED");assertThat(evaluation.evaluate(Long.parseLong(circle))).isEqualTo("NOT_DUE");
  assertThat(db.queryForObject("SELECT COUNT(*) FROM community_circle_evaluations WHERE circle_id=?",Long.class,circle)).isEqualTo(2);
 }
 @Test void exactMemberAuthorAndPublishedRevisionSnapshotPromotesWithoutRetroactiveRevocation()throws Exception{
  long owner=eligible();String circle=circle(owner);long a=actor("LEARNER",true),b=actor("LEARNER",true),c=actor("LEARNER",false),d=actor("LEARNER",false);
  for(long member:new long[]{a,b,c,d})call(member,put("/api/v1/community/circles/"+circle+"/membership"),200);
  for(long author:new long[]{owner,owner,a,a,b})fixturePost(author,circle);
  long suspended=fixturePost(a,circle);db.update("UPDATE content_resources SET visibility_status='SUSPENDED' WHERE id=?",suspended);fixturePost(actor("LEARNER",true),circle);
  due(circle);assertThat(evaluation.evaluate(Long.parseLong(circle))).isEqualTo("FORMAL");
  assertThat(db.queryForList("SELECT user_id FROM user_notifications WHERE kind='CIRCLE_OBSERVATION' AND relative_path=?",Long.class,"/community/circles/"+circle))
          .containsExactlyInAnyOrder(owner,a,b,c,d);
  var snapshot=json.readTree(db.queryForObject("SELECT snapshot FROM community_circle_evaluations WHERE circle_id=?",String.class,circle));assertThat(snapshot.path("members").size()).isEqualTo(5);assertThat(snapshot.path("establishedMembers").asInt()).isEqualTo(3);assertThat(snapshot.path("authors").size()).isEqualTo(3);assertThat(snapshot.path("posts").size()).isEqualTo(5);
  call(a,delete("/api/v1/community/circles/"+circle+"/membership"),200);assertThat(evaluation.evaluate(Long.parseLong(circle))).isEqualTo("NOT_DUE");var detail=call(owner,get("/api/v1/community/circles/"+circle),200);assertThat(detail.path("lifecycle").asText()).isEqualTo("FORMAL");assertThat(detail.toString()).doesNotContain("registeredAt","pendingCases","revisionId");
 }
 @Test void pendingReportDefersWithoutUsingExtensionAndRepeatingScanIsIdempotent()throws Exception{
  long owner=eligible(),reporter=actor("LEARNER",true);String circle=circle(owner);long post=fixturePost(owner,circle);long revision=db.queryForObject("SELECT published_revision_id FROM content_resources WHERE id=?",Long.class,post);
  var report=cmd(reporter,"community/reports",Map.of("targetKind","RESOURCE","targetId",""+post,"observedRevisionId",""+revision,"reasonCode","OTHER","description","Please check"),201);
  due(circle);assertThat(evaluation.evaluate(Long.parseLong(circle))).isEqualTo("REPORT_DEFERRED");assertThat(evaluation.evaluate(Long.parseLong(circle))).isEqualTo("UNCHANGED");assertThat(db.queryForObject("SELECT extension_count FROM community_circles WHERE id=?",Integer.class,circle)).isZero();
  long another=actor("LEARNER",true);call(another,put("/api/v1/community/circles/"+circle+"/membership"),200);assertThat(evaluation.evaluate(Long.parseLong(circle))).isEqualTo("REPORT_DEFERRED");assertThat(db.queryForObject("SELECT COUNT(*) FROM user_notifications WHERE user_id=? AND kind='CIRCLE_OBSERVATION'",Long.class,owner)).isEqualTo(1);

 }
 @Test void ordinaryProfileApprovalRequiresExplicitConflictDeclaration()throws Exception{
  long owner=eligible(),governor=actor("COMMUNITY_MODERATOR",true);String circle=circle(owner);var input=new HashMap<String,Object>(application("New name "+UUID.randomUUID()));input.put("lockVersion",0);
  var app=call(owner,body(patch("/api/v1/community/circles/"+circle+"/profile").header("Idempotency-Key",UUID.randomUUID().toString()),input),201);
  cmd(governor,"governance/circle-applications/"+app.path("id").asText()+"/decisions",Map.of("lockVersion",0,"decision","APPROVED","reason","No conflict declaration supplied"),400);
  cmd(governor,"governance/circle-applications/"+app.path("id").asText()+"/decisions",Map.of("lockVersion",0,"decision","APPROVED","reason","Independent ordinary review","conflictFree",true),200);
  assertThat(call(owner,get("/api/v1/community/circles/"+circle),200).path("name").asText()).isEqualTo(input.get("name"));
 }
 @Test void concurrentCommandsReserveOnlyOneObservingSlotAndReplayDoesNotDuplicate()throws Exception{
  long owner=eligible();var start=new CountDownLatch(1);var pool=Executors.newFixedThreadPool(2);
  try{var tasks=new ArrayList<Future<Integer>>();for(int i=0;i<2;i++){String name="Concurrent "+UUID.randomUUID();tasks.add(pool.submit(()->{start.await();return mvc.perform(body(post("/api/v1/community/circle-applications").header("Idempotency-Key",UUID.randomUUID().toString()),application(name)).with(user(""+owner))).andReturn().getResponse().getStatus();}));}start.countDown();assertThat(tasks.get(0).get(30,TimeUnit.SECONDS)+tasks.get(1).get(30,TimeUnit.SECONDS)).isEqualTo(610);assertThat(db.queryForObject("SELECT COUNT(*) FROM community_circles WHERE owner_id=?",Long.class,owner)).isEqualTo(1);}finally{pool.shutdownNow();}
  long second=eligible();String key=UUID.randomUUID().toString();var data=application("Replay "+UUID.randomUUID());var one=call(second,body(post("/api/v1/community/circle-applications").header("Idempotency-Key",key),data),201);var two=call(second,body(post("/api/v1/community/circle-applications").header("Idempotency-Key",key),data),201);assertThat(two.path("id")).isEqualTo(one.path("id"));
 }
 @Test void disablingAccountImmediatelyRemovesMembershipAndPausesOwnershipWithoutRestoringOnEnable()throws Exception{
  long owner=eligible(),admin=actor("ADMIN",true);String circle=circle(owner);
  identity.status(admin,owner,new cn.tcm.platform.identity.api.IdentityDtos.Status("DISABLED"));assertThat(db.queryForObject("SELECT management_status FROM community_circles WHERE id=?",String.class,circle)).isEqualTo("UNMANAGED");assertThat(db.queryForObject("SELECT state FROM community_circle_members WHERE circle_id=? AND user_id=?",String.class,circle,owner)).isEqualTo("REMOVED");assertThat(evaluation.evaluate(Long.parseLong(circle))).isEqualTo("PAUSED");
  identity.status(admin,owner,new cn.tcm.platform.identity.api.IdentityDtos.Status("ACTIVE"));assertThat(db.queryForObject("SELECT owner_id FROM community_circles WHERE id=?",Long.class,circle)).isNull();assertThat(call(owner,get("/api/v1/community/circles/"+circle),200).path("joined").asBoolean()).isFalse();
 }
 @Test void nameNormalizationIsGlobalAndCirclePinDoesNotGrantPurposePinRights()throws Exception{
  long owner=eligible(),other=eligible();String name="Case "+UUID.randomUUID();String circle=cmd(owner,"community/circle-applications",application(name),201).path("circleId").asText();cmd(other,"community/circle-applications",application(name.toUpperCase(Locale.ROOT)),409);
  long postId=fixturePost(other,circle);var post=call(other,get("/api/v1/posts/"+postId),200);call(owner,body(put("/api/v1/community/circles/"+circle+"/posts/"+post.path("id").asText()+"/pin"),Map.of("lockVersion",0,"pinned",true)),200);
  assertThat(db.queryForObject("SELECT is_pinned FROM community_post_profiles WHERE resource_id=?",Boolean.class,post.path("id").asLong())).isFalse();assertThat(call(owner,get("/api/v1/posts/"+post.path("id").asText()),200).path("circle").path("pinned").asBoolean()).isTrue();
 }
 @Test void circlePinHonorsPurposeReadOnlyAndEvidenceIsGovernanceOnly()throws Exception{
  long owner=eligible(),governor=actor("COMMUNITY_MODERATOR",true),admin=actor("ADMIN",true);String circle=circle(owner);long post=fixturePost(owner,circle);due(circle);evaluation.evaluate(Long.parseLong(circle));
  call(owner,get("/api/v1/governance/circles/"+circle+"/evaluations"),403);
  call(admin,get("/api/v1/governance/circles/"+circle+"/evaluations"),403);
  var history=call(governor,get("/api/v1/governance/circles/"+circle+"/evaluations"),200);assertThat(history.path("items").get(0).path("snapshot").path("posts").get(0).path("revisionId").asText()).isNotEmpty();
  db.update("UPDATE community_sections SET active=0 WHERE id=?",section());
  try{call(owner,body(put("/api/v1/community/circles/"+circle+"/posts/"+post+"/pin"),Map.of("lockVersion",0,"pinned",true)),409);}finally{db.update("UPDATE community_sections SET active=1 WHERE id=?",section());}
 }
 @Test void pendingApprovalRechecksCurrentEligibilityAndRejectsSelfReview()throws Exception{
  long owner=eligible(),governor=actor("COMMUNITY_MODERATOR",true),admin=actor("ADMIN",true);
  long previous=db.queryForObject("SELECT policy_id FROM community_governance_policy_heads WHERE id=1",Long.class);
  String marker="hold_"+UUID.randomUUID();
  var rule=new LinkedHashMap<String,Object>();rule.put("id","circle-hold");rule.put("enabled",true);rule.put("theme","ORDINARY");rule.put("targets",List.of("SECTION_APPLICATION"));rule.put("field","TITLE");rule.put("any",List.of(marker));rule.put("all",List.of());rule.put("exceptions",List.of());rule.put("action","HOLD");rule.put("reviewClass","ORDINARY");rule.put("message","Review required");
  var policy=cmd(admin,"admin/community/governance-policies",Map.of("config",Map.of("schemaVersion",1,"rules",List.of(rule)),"reason","Isolated G4 review fixture"),201);
  db.update("UPDATE community_governance_policy_heads SET policy_id=?,lock_version=lock_version+1 WHERE id=1",policy.path("policyId").asLong());
  try{
   var app=cmd(owner,"community/circle-applications",application(marker),201);assertThat(app.path("status").asText()).isEqualTo("PENDING");
   db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code='COMMUNITY_MODERATOR'",owner);
   cmd(owner,"governance/circle-applications/"+app.path("id").asText()+"/decisions",Map.of("lockVersion",0,"decision","APPROVED","reason","Self review","conflictFree",true),403);
   db.update("UPDATE content_resources SET visibility_status='SUSPENDED' WHERE owner_id=?",owner);
   cmd(governor,"governance/circle-applications/"+app.path("id").asText()+"/decisions",Map.of("lockVersion",0,"decision","APPROVED","reason","Eligibility must be current","conflictFree",true),409);
   assertThat(call(owner,get("/api/v1/me/community/circle-applications/"+app.path("id").asText()),200).path("status").asText()).isEqualTo("PENDING");
   assertThat(db.queryForObject("SELECT COUNT(*) FROM community_circles WHERE owner_id=?",Long.class,owner)).isZero();
  }finally{db.update("UPDATE community_governance_policy_heads SET policy_id=?,lock_version=lock_version+1 WHERE id=1",previous);}
 }
 @Test void policyActivationIsExplicitVersionedAndDoesNotRewriteExistingCircle()throws Exception{
  long owner=eligible(),admin=actor("ADMIN",true),governor=actor("COMMUNITY_MODERATOR",true);String circle=circle(owner);
  var old=call(admin,get("/api/v1/admin/community/circle-policies"),200);String prior=old.path("policyId").asText();
  var config=old.path("items").get(0).path("config").deepCopy();((com.fasterxml.jackson.databind.node.ObjectNode)config).put("minPublicPosts",4);
  call(governor,get("/api/v1/admin/community/circle-policies"),403);
  var created=cmd(admin,"admin/community/circle-policies",Map.of("config",config,"reason","Isolated policy version"),201);
  assertThat(call(admin,get("/api/v1/admin/community/circle-policies"),200).path("policyId").asText()).isEqualTo(prior);
  cmd(admin,"admin/community/circle-policies/"+created.path("id").asText()+"/activate",Map.of("lockVersion",old.path("lockVersion").asInt(),"reason","Explicit activation"),200);
  try{
   cmd(admin,"admin/community/circle-policies/"+prior+"/activate",Map.of("lockVersion",old.path("lockVersion").asInt(),"reason","Stale version"),409);
   assertThat(db.queryForObject("SELECT CAST(policy_id AS CHAR) FROM community_circles WHERE id=?",String.class,circle)).isEqualTo(prior);
  }finally{var current=call(admin,get("/api/v1/admin/community/circle-policies"),200);cmd(admin,"admin/community/circle-policies/"+prior+"/activate",Map.of("lockVersion",current.path("lockVersion").asInt(),"reason","Restore fixture policy"),200);}
 }
 @Test void simultaneousObservationScansProduceOneDecisionAndOneNotice()throws Exception{
  long owner=eligible();String circle=circle(owner);due(circle);var pool=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);
  try{var one=pool.submit(()->{start.await();return evaluation.evaluate(Long.parseLong(circle));});var two=pool.submit(()->{start.await();return evaluation.evaluate(Long.parseLong(circle));});start.countDown();assertThat(List.of(one.get(30,TimeUnit.SECONDS),two.get(30,TimeUnit.SECONDS))).containsExactlyInAnyOrder("EXTENDED","NOT_DUE");}
  finally{pool.shutdownNow();}
  assertThat(db.queryForObject("SELECT COUNT(*) FROM community_circle_evaluations WHERE circle_id=?",Long.class,circle)).isEqualTo(1);
  assertThat(db.queryForObject("SELECT COUNT(*) FROM user_notifications WHERE user_id=? AND kind='CIRCLE_OBSERVATION'",Long.class,owner)).isEqualTo(1);
 }
 @Test void eligibilityAndDeadlineUseExactClockBoundariesAndOnlyCurrentPublicPosts()throws Exception{
  var fixed=(AdjustableClock)clock;fixed.now=java.time.Instant.parse("2026-12-08T04:00:00Z");long owner=eligible();
  db.update("UPDATE sys_users SET created_at=? WHERE id=?",java.time.LocalDateTime.ofInstant(fixed.now.minus(java.time.Duration.ofDays(7)).plusMillis(1),java.time.ZoneOffset.UTC),owner);
  assertThat(call(owner,get("/api/v1/me/community/circle-eligibility"),200).path("eligible").asBoolean()).isFalse();
  db.update("UPDATE sys_users SET created_at=? WHERE id=?",java.time.LocalDateTime.ofInstant(fixed.now.minus(java.time.Duration.ofDays(7)),java.time.ZoneOffset.UTC),owner);
  assertThat(call(owner,get("/api/v1/me/community/circle-eligibility"),200).path("eligible").asBoolean()).isTrue();
  long post=db.queryForObject("SELECT MIN(id) FROM content_resources WHERE owner_id=?",Long.class,owner);db.update("UPDATE content_resources SET visibility_status='SUSPENDED' WHERE id=?",post);
  assertThat(call(owner,get("/api/v1/me/community/circle-eligibility"),200).path("publicPostCount").asInt()).isEqualTo(2);db.update("UPDATE content_resources SET visibility_status='PUBLISHED' WHERE id=?",post);
  String circle=circle(owner);fixed.now=fixed.now.plus(java.time.Duration.ofDays(7)).minusMillis(1);assertThat(evaluation.evaluate(Long.parseLong(circle))).isEqualTo("NOT_DUE");fixed.now=fixed.now.plusMillis(1);assertThat(evaluation.evaluate(Long.parseLong(circle))).isEqualTo("EXTENDED");
 }

}
