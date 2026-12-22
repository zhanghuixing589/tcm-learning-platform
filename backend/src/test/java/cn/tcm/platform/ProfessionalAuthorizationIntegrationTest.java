package cn.tcm.platform;


import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties="tcm.jobs.enabled=false") @AutoConfigureMockMvc @Transactional
class ProfessionalAuthorizationIntegrationTest {
 @Autowired MockMvc mvc; @Autowired ObjectMapper json; @Autowired JdbcTemplate db;
 @org.springframework.test.context.bean.override.mockito.MockitoBean java.time.Clock clock;
 Instant now;
 @Autowired org.springframework.transaction.PlatformTransactionManager transactions;
 @Autowired cn.tcm.platform.identity.application.ProfessionalAuthorizationService professional;
 @Autowired cn.tcm.platform.source.application.SourceRights sourceRights;
 @org.junit.jupiter.api.BeforeEach void time(){now=Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS);org.mockito.Mockito.when(clock.instant()).thenReturn(now);org.mockito.Mockito.when(clock.getZone()).thenReturn(java.time.ZoneOffset.UTC);}
 long actor(String role){String name="pa_"+UUID.randomUUID().toString().replace("-",""); db.update("INSERT INTO sys_users(username,password_hash,nickname) VALUES(?,'unused','授权夹具')",name);long id=db.queryForObject("SELECT id FROM sys_users WHERE username=?",Long.class,name);db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code IN ('LEARNER',?)",id,role);return id;}
 JsonNode call(long actor,MockHttpServletRequestBuilder req,Object input,int expected)throws Exception {if(input!=null)req.contentType("application/json").content(json.writeValueAsString(input));return json.readTree(mvc.perform(req.with(user(Long.toString(actor)))).andExpect(status().is(expected)).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8)).path("data");}
 String domain(long admin,String name)throws Exception{return call(admin,post("/api/v1/admin/professional/domains"),Map.of("code","test-"+UUID.randomUUID().toString().substring(0,8),"name",name+"（授权夹具 "+UUID.randomUUID().toString().substring(0,8)+"）","keywords",List.of(name),"active",true),201).path("id").asText();}
 Map<String,Object> grant(String user,String domain,String op){return new LinkedHashMap<>(Map.of("userId",user,"domainId",domain,"operation",op,"startsAt",Instant.now().minusSeconds(3600).toString(),"expiresAt",Instant.now().plusSeconds(3600).toString(),"status","ACTIVE","evidence","核验凭据编号 PA-1"));}
 @Test void retiredReviewerCannotBeUsedAsProfessionalIdentity()throws Exception{
  long admin=actor("ADMIN"),legacy=actor("REVIEWER");String d=domain(admin,"P6专业角色门禁");
  call(admin,post("/api/v1/admin/professional/authorizations"),grant(""+legacy,d,"SOURCE_ADMISSION"),400);
  assertThat(db.queryForObject("SELECT COUNT(*) FROM professional_authorizations WHERE user_id=?",Long.class,legacy)).isZero();
 }
 @Test void onlyAdminCanManageIndependentDomainsAndCannotAuthorizeThemselves()throws Exception{
  long admin=actor("ADMIN"), reviewer=actor("PROFESSIONAL_REVIEWER");String d=domain(admin,"中医诊断学");
  call(reviewer,post("/api/v1/admin/professional/domains"),Map.of("code","denied","name","不应创建","keywords",List.of(),"active",true),403);
  call(admin,post("/api/v1/admin/professional/authorizations"),grant(""+admin,d,"SOURCE_ADMISSION"),403);
  JsonNode g=call(admin,post("/api/v1/admin/professional/authorizations"),grant(""+reviewer,d,"SOURCE_ADMISSION"),201);
  assertThat(g.path("verifiedBy").asText()).isEqualTo(""+admin);
  var bad=grant(""+reviewer,d,"ALL");call(admin,post("/api/v1/admin/professional/authorizations"),bad,400);
 }
 @Test void sourceRequiresSupplementAndProfessionalConfirmationAndRevocationWinsBeforeDecision()throws Exception{
  long admin=actor("ADMIN"), owner=actor("CONTRIBUTOR"), reviewer=actor("PROFESSIONAL_REVIEWER");
  String d=domain(admin,"中医诊断学"), other=domain(admin,"中药药理学");
  JsonNode g=call(admin,post("/api/v1/admin/professional/authorizations"),grant(""+reviewer,d,"SOURCE_ADMISSION"),201);
  JsonNode source=call(owner,post("/api/v1/source-documents"),Map.of("title","中医诊断学教材","sourceType","WEB","sourceUrl","https://example.com","rights",Map.of("licenseType","PUBLIC_DOMAIN","copyrightSource","公开授权依据","authorizationScope","引用","publicReadingAllowed",false,"publicDownloadAllowed",false,"quoteDisplayAllowed",true,"ragUseAllowed",false)),200);
  String sourceId=source.path("id").asText();call(owner,post("/api/v1/source-documents/"+sourceId+"/submit"),Map.of(),200);
  String task=db.queryForObject("SELECT id FROM review_tasks WHERE document_id=?",String.class,sourceId);
  JsonNode initial=call(owner,get("/api/v1/professional/classifications/SOURCE/"+sourceId),null,200);
  assertThat(initial.path("systemDomainIds").toString()).contains(d);
  call(reviewer,post("/api/v1/reviews/"+task+"/claim"),Map.of("lockVersion",0),409);
  call(owner,post("/api/v1/professional/classifications/"+task+"/supplement"),Map.of("domainIds",List.of(other),"lockVersion",0,"note","补充药理内容"),200);
  call(reviewer,post("/api/v1/reviews/"+task+"/professional-confirmation"),Map.of("domainIds",List.of(d,other),"lockVersion",1,"note","确认"),403);
  call(admin,post("/api/v1/admin/professional/authorizations"),grant(""+reviewer,other,"SOURCE_ADMISSION"),201);
  call(reviewer,post("/api/v1/reviews/"+task+"/professional-confirmation"),Map.of("domainIds",List.of(d,other),"lockVersion",1,"note","两域实质涉及，确认"),200);
  call(reviewer,post("/api/v1/reviews/"+task+"/claim"),Map.of("lockVersion",2),200);
  call(reviewer,post("/api/v1/reviews/"+task+"/decisions"),Map.of("lockVersion",3,"decision","APPROVED","note","缺少分项意见"),409);
  var revoked=grant(""+reviewer,d,"SOURCE_ADMISSION");revoked.put("status","REVOKED");revoked.put("expectedVersion",0);
  call(admin,patch("/api/v1/admin/professional/authorizations/"+g.path("id").asText()),revoked,200);
  call(reviewer,post("/api/v1/reviews/"+task+"/decisions"),Map.of("lockVersion",3,"decision","APPROVED","note","不得通过"),403);
  assertThat(db.queryForObject("SELECT review_state FROM source_documents WHERE id=?",String.class,sourceId)).isEqualTo("IN_REVIEW");
  long replacement=actor("PROFESSIONAL_REVIEWER");
  call(admin,post("/api/v1/admin/professional/authorizations"),grant(""+replacement,d,"SOURCE_ADMISSION"),201);
  call(admin,post("/api/v1/admin/professional/authorizations"),grant(""+replacement,other,"SOURCE_ADMISSION"),201);
  call(replacement,post("/api/v1/reviews/"+task+"/claim"),Map.of("lockVersion",3),200);
  assertThat(db.queryForObject("SELECT reviewer_id FROM review_tasks WHERE id=?",Long.class,task)).isEqualTo(replacement);
  assertThat(db.queryForObject("SELECT COUNT(*) FROM review_events WHERE review_task_id=? AND action='CLAIM'",Long.class,task)).isEqualTo(2);
 }
 @Test @Transactional(propagation=org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
 void committedRevocationBlocksAnAlreadyOpenedDecisionTransaction()throws Exception{
  long admin=actor("ADMIN"),owner=actor("CONTRIBUTOR"),reviewer=actor("PROFESSIONAL_REVIEWER");
  String domain=domain(admin,"并发范围"+UUID.randomUUID().toString().substring(0,8));
  var g=call(admin,post("/api/v1/admin/professional/authorizations"),grant(""+reviewer,domain,"SOURCE_ADMISSION"),201);
  String doc=submittedSource(owner,"并发资料"),task=task(doc);
  call(reviewer,post("/api/v1/reviews/"+task+"/professional-confirmation"),Map.of("domainIds",List.of(domain),"lockVersion",0,"note","核对主题"),200);
  var executor=java.util.concurrent.Executors.newFixedThreadPool(2);
  var revoked=new java.util.concurrent.CountDownLatch(1);var release=new java.util.concurrent.CountDownLatch(1);
  try{
   var revoke=executor.submit(()->new org.springframework.transaction.support.TransactionTemplate(transactions).execute(status->{
    professional.saveGrant(admin,Long.parseLong(g.path("id").asText()),new cn.tcm.platform.identity.application.ProfessionalAuthorizationService.GrantInput(""+reviewer,domain,"SOURCE_ADMISSION",now.minusSeconds(3600),now.plusSeconds(3600),"REVOKED","并发核验","撤销资质",0));
    revoked.countDown();try{if(!release.await(10,java.util.concurrent.TimeUnit.SECONDS))throw new IllegalStateException("barrier timeout");}catch(InterruptedException e){throw new RuntimeException(e);}return true;
   }));
   assertThat(revoked.await(10,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
   var decision=executor.submit(()->call(reviewer,post("/api/v1/reviews/"+task+"/decisions"),Map.of("lockVersion",1,"decision","APPROVED","note","不得绕过撤权"),403));
   org.junit.jupiter.api.Assertions.assertThrows(java.util.concurrent.TimeoutException.class,()->decision.get(200,java.util.concurrent.TimeUnit.MILLISECONDS));
   release.countDown();assertThat(revoke.get(15,java.util.concurrent.TimeUnit.SECONDS)).isTrue();decision.get(15,java.util.concurrent.TimeUnit.SECONDS);
   assertThat(db.queryForObject("SELECT status FROM review_tasks WHERE id=?",String.class,task)).isEqualTo("PENDING");
   assertThat(db.queryForObject("SELECT COUNT(*) FROM review_events WHERE review_task_id=? AND action='APPROVE'",Long.class,task)).isZero();
  }finally{
   release.countDown();executor.shutdownNow();executor.awaitTermination(15,java.util.concurrent.TimeUnit.SECONDS);
   db.update("DELETE FROM review_events WHERE review_task_id=?",task);db.update("DELETE FROM review_tasks WHERE id=?",task);db.update("DELETE FROM source_documents WHERE id=?",doc);
   db.update("DELETE FROM professional_authorizations WHERE domain_id=?",domain);db.update("DELETE FROM professional_domains WHERE id=?",domain);
   for(long user:List.of(admin,owner,reviewer)){db.update("DELETE FROM sys_audit_logs WHERE actor_id=?",user);db.update("DELETE FROM sys_user_roles WHERE user_id=?",user);db.update("DELETE FROM user_notifications WHERE user_id=?",user);
    NotificationSyncFixtures.clear(db,user);
    db.update("DELETE FROM sys_users WHERE id=?",user);}
  }
 }
 String submittedSource(long owner,String title)throws Exception{
  var source=call(owner,post("/api/v1/source-documents"),Map.of("title",title,"sourceType","WEB","sourceUrl","https://example.com","rights",Map.of("licenseType","PUBLIC_DOMAIN","copyrightSource","PA test","authorizationScope","citation","publicReadingAllowed",false,"publicDownloadAllowed",false,"quoteDisplayAllowed",true,"ragUseAllowed",false)),200);
  String document=source.path("id").asText();call(owner,post("/api/v1/source-documents/"+document+"/submit"),Map.of(),200);return document;
 }
 @Test void excerptPrivilegeUsesItsSourceIdentityAndCannotBorrowAnotherSourceScope()throws Exception{
  long admin=actor("ADMIN"),owner=actor("CONTRIBUTOR"),one=actor("PROFESSIONAL_REVIEWER"),two=actor("PROFESSIONAL_REVIEWER");
  String first=domain(admin,"经络甲域"),second=domain(admin,"本草乙域");
  call(admin,post("/api/v1/admin/professional/authorizations"),grant(""+one,first,"SOURCE_ADMISSION"),201);
  call(admin,post("/api/v1/admin/professional/authorizations"),grant(""+two,second,"SOURCE_ADMISSION"),201);
  String firstDoc=submittedSource(owner,"经络甲域材料"),secondDoc=submittedSource(owner,"本草乙域材料");
  call(one,post("/api/v1/reviews/"+task(firstDoc)+"/professional-confirmation"),Map.of("domainIds",List.of(first),"lockVersion",0,"note","甲域确认"),200);
  call(two,post("/api/v1/reviews/"+task(secondDoc)+"/professional-confirmation"),Map.of("domainIds",List.of(second),"lockVersion",0,"note","乙域确认"),200);
  // ownedExcerpt projects x.id and x.document_id: the former must never act as the source ID.
  var excerpt=new LinkedHashMap<String,Object>(Map.of("id",Long.parseLong(firstDoc),"document_id",Long.parseLong(secondDoc),"submitted_by",owner,"availability","ACTIVE","review_state","APPROVED","public_reading_allowed",false));
  assertThat(sourceRights.privileged(one,excerpt)).isFalse();assertThat(sourceRights.canRead(one,excerpt)).isFalse();
  assertThat(sourceRights.privileged(two,excerpt)).isTrue();
 }
 @Test void adminCanRevokeAnExistingGrantAfterAccountDisablingAndRoleRemoval()throws Exception{
  long admin=actor("ADMIN"),reviewer=actor("PROFESSIONAL_REVIEWER");String domain=domain(admin,"资格生命周期");
  var g=call(admin,post("/api/v1/admin/professional/authorizations"),grant(""+reviewer,domain,"SOURCE_ADMISSION"),201);
  call(admin,patch("/api/v1/admin/professional/domains/"+domain),Map.of("code","lifecycle-disabled-domain","name","资格生命周期","keywords",List.of(),"active",false,"expectedVersion",0),200);
  db.update("UPDATE sys_users SET status='DISABLED' WHERE id=?",reviewer);
  db.update("DELETE ur FROM sys_user_roles ur JOIN sys_roles r ON r.id=ur.role_id WHERE ur.user_id=? AND r.code='PROFESSIONAL_REVIEWER'",reviewer);
  var revoked=grant(""+reviewer,domain,"SOURCE_ADMISSION");revoked.put("status","REVOKED");revoked.put("reason","账号已停用，关闭残留资格");revoked.put("expectedVersion",0);
  call(admin,patch("/api/v1/admin/professional/authorizations/"+g.path("id").asText()),revoked,200);
  revoked.put("status","ACTIVE");revoked.put("expectedVersion",1);
  call(admin,patch("/api/v1/admin/professional/authorizations/"+g.path("id").asText()),revoked,409);
 }
 String task(String document){return db.queryForObject("SELECT id FROM review_tasks WHERE document_id=?",String.class,document);}
 @Test void expiryIsExclusiveAndListDetailClaimAndDecisionUseTheSameClock()throws Exception{
  long admin=actor("ADMIN"),owner=actor("CONTRIBUTOR"),reviewer=actor("PROFESSIONAL_REVIEWER");String d=domain(admin,"方剂学");
  var input=grant(""+reviewer,d,"SOURCE_ADMISSION");input.put("startsAt",now.toString());input.put("expiresAt",now.plusSeconds(60).toString());
  call(admin,post("/api/v1/admin/professional/authorizations"),input,201);
  long baseline=call(reviewer,get("/api/v1/reviews"),null,200).path("total").asLong();
  String doc=submittedSource(owner,"方剂学教材"),task=task(doc);
  call(reviewer,post("/api/v1/reviews/"+task+"/professional-confirmation"),Map.of("domainIds",List.of(d),"lockVersion",0,"note","确认方剂专业"),200);
  assertThat(call(reviewer,get("/api/v1/reviews"),null,200).path("total").asLong()).isEqualTo(baseline+1);
  org.mockito.Mockito.when(clock.instant()).thenReturn(now.plusSeconds(60));
  assertThat(call(reviewer,get("/api/v1/reviews"),null,200).path("total").asLong()).isZero();
  call(reviewer,get("/api/v1/reviews/"+task),null,403);call(reviewer,get("/api/v1/source-documents/"+doc),null,404);
  call(reviewer,post("/api/v1/reviews/"+task+"/claim"),Map.of("lockVersion",1),403);
  call(reviewer,post("/api/v1/reviews/"+task+"/decisions"),Map.of("lockVersion",1,"decision","APPROVED","note","expired"),403);
 }
 @Test void roleAloneWrongOperationAndWrongDomainCannotReadOrReviewAndPaginationIsFiltered()throws Exception{
  long admin=actor("ADMIN"),owner=actor("CONTRIBUTOR"),reviewer=actor("PROFESSIONAL_REVIEWER"),legacy=actor("REVIEWER");String d=domain(admin,"针灸学"),other=domain(admin,"中药学");
  String doc=submittedSource(owner,"针灸学专著"),task=task(doc);
  for(long actor:List.of(admin,reviewer,legacy)){call(actor,get("/api/v1/reviews/"+task),null,403);call(actor,get("/api/v1/source-documents/"+doc),null,404);}
  call(admin,post("/api/v1/admin/professional/authorizations"),grant(""+reviewer,d,"KNOWLEDGE_REVIEW"),201);
  call(reviewer,get("/api/v1/reviews/"+task),null,403);
  call(admin,post("/api/v1/admin/professional/authorizations"),grant(""+reviewer,other,"SOURCE_ADMISSION"),201);
  call(reviewer,get("/api/v1/reviews/"+task),null,403);
  long baseline=call(reviewer,get("/api/v1/reviews"),null,200).path("total").asLong();
  String otherDoc=submittedSource(owner,"中药学专著");
  var page=call(reviewer,get("/api/v1/reviews").param("pageSize","1").param("page",Long.toString(baseline+1)),null,200);
  assertThat(page.path("total").asLong()).isEqualTo(baseline+1);assertThat(page.path("items").get(0).path("documentId").asText()).isEqualTo(otherDoc);
 }
 @Test void approvedSourceRetainsDecisionSnapshotAfterRevocationAndCreatesNoKnowledgeOrIndex()throws Exception{
  long admin=actor("ADMIN"),owner=actor("CONTRIBUTOR"),reviewer=actor("PROFESSIONAL_REVIEWER");String d=domain(admin,"中医基础理论");
  String other=domain(admin,"本草证据学");
  call(admin,post("/api/v1/admin/professional/authorizations"),grant(""+reviewer,other,"SOURCE_ADMISSION"),201);
  var g=call(admin,post("/api/v1/admin/professional/authorizations"),grant(""+reviewer,d,"SOURCE_ADMISSION"),201);
  String doc=submittedSource(owner,"中医基础理论教材"),task=task(doc);
  call(reviewer,post("/api/v1/reviews/"+task+"/professional-confirmation"),Map.of("domainIds",List.of(d,other),"lockVersion",0,"note","专业依据确认"),200);
  call(reviewer,post("/api/v1/reviews/"+task+"/decisions"),Map.of("lockVersion",1,"decision","APPROVED","note","缺少第二主题","professionalOpinions",List.of(Map.of("domainId",d,"decision","APPROVED","note","第一域通过"))),409);
  call(reviewer,post("/api/v1/reviews/"+task+"/decisions"),Map.of("lockVersion",1,"decision","APPROVED","note","存在阻断","professionalOpinions",List.of(Map.of("domainId",d,"decision","APPROVED","note","第一域通过"),Map.of("domainId",other,"decision","REJECTED","note","证据不足"))),409);
  call(reviewer,post("/api/v1/reviews/"+task+"/decisions"),Map.of("lockVersion",1,"decision","APPROVED","note","来源准入","professionalOpinions",List.of(Map.of("domainId",d,"decision","APPROVED","note","第一域通过"),Map.of("domainId",other,"decision","APPROVED","note","证据补足"))),200);
  String snapshot=db.queryForObject("SELECT authorization_snapshot FROM review_tasks WHERE id=?",String.class,task);
  assertThat(json.readTree(snapshot).path("grants").findValuesAsText("id")).contains(g.path("id").asText());
  assertThat(json.readTree(snapshot).path("opinions").size()).isEqualTo(2);
  var revoked=grant(""+reviewer,d,"SOURCE_ADMISSION");revoked.put("status","REVOKED");revoked.put("expectedVersion",0);revoked.put("reason","资质撤销");
  call(admin,patch("/api/v1/admin/professional/authorizations/"+g.path("id").asText()),revoked,200);
  assertThat(db.queryForObject("SELECT authorization_snapshot FROM review_tasks WHERE id=?",String.class,task)).isEqualTo(snapshot);
  var publicMetadata=call(reviewer,get("/api/v1/source-documents/"+doc),null,200);
  assertThat(publicMetadata.path("access").isObject()).isTrue();
  assertThat(publicMetadata.path("access").path("review").asBoolean()).isFalse();assertThat(publicMetadata.path("access").path("read").asBoolean()).isFalse();
  assertThat(db.queryForObject("SELECT COUNT(*) FROM content_resources WHERE owner_id=?",Long.class,owner)).isZero();
  assertThat(db.queryForObject("SELECT COUNT(*) FROM async_jobs WHERE document_id=?",Long.class,doc)).isZero();
 }
 @Test void preReviewRejectsSelfEmptyScopesStaleUpdatesAndUnavailableDomains()throws Exception{
  long admin=actor("ADMIN"),owner=actor("CONTRIBUTOR"),reviewer=actor("PROFESSIONAL_REVIEWER");String d=domain(admin,"诊断方法学");
  call(admin,post("/api/v1/admin/professional/authorizations"),grant(""+reviewer,d,"SOURCE_ADMISSION"),201);
  String doc=submittedSource(owner,"未命中目录的教材"),task=task(doc);
  call(owner,post("/api/v1/reviews/"+task+"/professional-confirmation"),Map.of("domainIds",List.of(d),"lockVersion",0,"note","本人"),403);
  call(reviewer,post("/api/v1/reviews/"+task+"/professional-confirmation"),Map.of("domainIds",List.of(),"lockVersion",0,"note","不能免审"),400);
  call(owner,post("/api/v1/professional/classifications/"+task+"/supplement"),Map.of("domainIds",List.of(d),"lockVersion",0,"note","补充"),200);
  call(owner,post("/api/v1/professional/classifications/"+task+"/supplement"),Map.of("domainIds",List.of(d),"lockVersion",0,"note","旧版本"),409);
  call(reviewer,post("/api/v1/reviews/"+task+"/professional-confirmation"),Map.of("domainIds",List.of(d),"lockVersion",1,"note","确认"),200);
  call(admin,patch("/api/v1/admin/professional/domains/"+d),Map.of("code","disabled-test","name","诊断方法学","keywords",List.of(),"active",false,"expectedVersion",0),200);
  call(reviewer,post("/api/v1/reviews/"+task+"/decisions"),Map.of("lockVersion",2,"decision","REJECTED","note","目录已停用"),403);
 }
 @Test void submissionCatalogHasTwelveRealDomainsWithoutReusingFixtureScopes()throws Exception{
  long admin=actor("ADMIN"),owner=actor("LEARNER");String fixture=domain(admin,"Workflow fixture catalog leak");
  var catalog=call(owner,get("/api/v1/professional/submission-domains"),null,200);
  assertThat(catalog.size()).isEqualTo(12);var names=new ArrayList<String>();for(var entry:catalog){names.add(entry.path("name").asText());assertThat(entry.path("keywords").size()).isZero();assertThat(entry.path("id").asText()).isNotEqualTo(fixture);}
  assertThat(names).containsExactly("中医基础理论","中医临床基础","方剂学","中医诊断学","中医内科学","中医外科学","中医骨伤科学","中医妇科学","中医儿科学","中医五官科学","针灸推拿学","中药学");
  assertThat(call(owner,get("/api/v1/professional/domains"),null,200).toString()).contains("Workflow fixture catalog leak");
  assertThat(db.queryForObject("SELECT COUNT(*) FROM professional_authorizations WHERE user_id=?",Long.class,owner)).isZero();
  mvc.perform(get("/api/v1/professional/submission-domains")).andExpect(status().isUnauthorized());
 }
}
