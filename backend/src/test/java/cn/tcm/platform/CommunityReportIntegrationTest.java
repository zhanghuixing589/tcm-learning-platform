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
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties="tcm.jobs.enabled=false") @AutoConfigureMockMvc @Transactional
class CommunityReportIntegrationTest {
 @Autowired MockMvc mvc; @Autowired JdbcTemplate db; @Autowired ContentSupport sql; @Autowired ObjectMapper json;
 long account(String role) {
  long id=sql.insert("INSERT INTO sys_users(username,password_hash,nickname) VALUES(?,'unused','举报验收')","report_"+UUID.randomUUID());
  db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code=?",id,role);return id;
 }
 JsonNode call(long actor,MockHttpServletRequestBuilder request,int expected)throws Exception {
  var permissions=db.queryForList("SELECT p.code FROM sys_permissions p JOIN sys_role_permissions rp ON rp.permission_id=p.id JOIN sys_user_roles ur ON ur.role_id=rp.role_id WHERE ur.user_id=?",String.class,actor).stream().map(SimpleGrantedAuthority::new).toList();
  return json.readTree(mvc.perform(request.with(user(Long.toString(actor)).authorities(permissions))).andExpect(status().is(expected)).andReturn().getResponse().getContentAsByteArray()).path("data");
 }
 MockHttpServletRequestBuilder body(MockHttpServletRequestBuilder request,Object value)throws Exception {return request.contentType("application/json").content(json.writeValueAsBytes(value));}
 JsonNode publishPost(long author)throws Exception {
  String section=db.queryForObject("SELECT CAST(id AS CHAR) FROM community_sections WHERE code='purpose-discussion'",String.class);
  return call(author,body(post("/api/v1/posts").header("Idempotency-Key",UUID.randomUUID().toString()),Map.of("sectionId",section,"title","固定版本举报","body","原始公开正文")),201);
 }
 Map<String,Object> input(String kind,String id,String version) {return Map.of("targetKind",kind,"targetId",id,"observedRevisionId",version,"reasonCode","OTHER","description","请核查该公开版本");}
 JsonNode report(long actor,Map<String,Object> input,String key,int code)throws Exception {return call(actor,body(post("/api/v1/community/reports").header("Idempotency-Key",key),input),code);}
 @Test void createsBoundReportMergesCasesAndKeepsVersionAfterEdit()throws Exception {
  long author=account("LEARNER"),a=account("LEARNER"),b=account("LEARNER"),governor=account("COMMUNITY_MODERATOR");var p=publishPost(author);
  var data=input("RESOURCE",p.path("id").asText(),p.path("revisionId").asText());String key=UUID.randomUUID().toString();
  var first=report(a,data,key,201);var replay=report(a,data,key,201);var second=report(b,data,UUID.randomUUID().toString(),201);
  assertThat(replay.path("id").asText()).isEqualTo(first.path("id").asText());assertThat(second.path("caseId").asText()).isEqualTo(first.path("caseId").asText());
  assertThat(first.path("snapshotStatus").asText()).isEqualTo("BOUND");assertThat(first.has("body")).isFalse();
  call(author,body(post("/api/v1/posts/"+p.path("id").asText()+"/revisions").header("Idempotency-Key",UUID.randomUUID().toString()),Map.of("baseRevisionId",p.path("revisionId").asText(),"lockVersion",0,"title","新版","body","替换后的正文")),201);
  assertThat(call(a,get("/api/v1/me/community/reports/"+first.path("id").asText()),200).path("observedRevisionId").asText()).isEqualTo(p.path("revisionId").asText());
  var detail=call(governor,get("/api/v1/community/governance/cases/"+first.path("caseId").asText()),200);
  assertThat(detail.path("target").path("body").asText()).isEqualTo("原始公开正文");assertThat(detail.path("reports").path("items").size()).isEqualTo(2);
  assertThat(detail.path("canDecide").asBoolean()).isTrue();
  report(a,data,UUID.randomUUID().toString(),409);
  var updated=new HashMap<>(data);updated.put("description","不能覆盖原举报");report(a,updated,key,409);
  assertThat(sql.count("SELECT COUNT(*) FROM community_report_events WHERE report_id=?",first.path("id").asText())).isEqualTo(1);
 }
 @Test void commentsBindTheirOwnRevisionAndRejectForeignOrHiddenTargets()throws Exception {
  long author=account("LEARNER"),reader=account("LEARNER");var p=publishPost(author);String id=p.path("id").asText();
  var c=call(author,body(post("/api/v1/posts/"+id+"/comments").header("Idempotency-Key",UUID.randomUUID().toString()),Map.of("body","公开评论")),201);
  var other=call(author,body(post("/api/v1/posts/"+id+"/comments").header("Idempotency-Key",UUID.randomUUID().toString()),Map.of("body","另一评论")),201);
  report(reader,input("COMMENT",c.path("id").asText(),other.path("revisionId").asText()),UUID.randomUUID().toString(),409);
  var valid=input("COMMENT",c.path("id").asText(),c.path("revisionId").asText());report(reader,valid,UUID.randomUUID().toString(),201);
  db.update("UPDATE community_comments SET status='HIDDEN' WHERE id=?",c.path("id").asText());
  report(reader,valid,UUID.randomUUID().toString(),404);
  db.update("UPDATE content_resources SET visibility_status='SUSPENDED' WHERE id=?",id);
  report(reader,input("COMMENT",other.path("id").asText(),other.path("revisionId").asText()),UUID.randomUUID().toString(),404);
 }
 @Test void ownReportsArePrivateAndCasePermissionIsCurrentAndFineGrained()throws Exception {
  long author=account("LEARNER"),reporter=account("LEARNER"),other=account("LEARNER"),governor=account("COMMUNITY_MODERATOR");var p=publishPost(author);
  var r=report(reporter,input("RESOURCE",p.path("id").asText(),p.path("revisionId").asText()),UUID.randomUUID().toString(),201);
  call(other,get("/api/v1/me/community/reports/"+r.path("id").asText()),404);
  assertThat(call(other,get("/api/v1/me/community/reports"),200).path("total").asInt()).isZero();
  for(String role:List.of("ADMIN","CONTENT_OPERATOR","REVIEWER"))call(account(role),get("/api/v1/community/governance/cases"),403);
  call(governor,get("/api/v1/community/governance/cases/"+r.path("caseId").asText()),200);
  db.update("DELETE FROM sys_user_roles WHERE user_id=?",governor);
  mvc.perform(get("/api/v1/community/governance/cases/"+r.path("caseId").asText()).with(user(Long.toString(governor)).authorities(new SimpleGrantedAuthority("community:case:manage")))).andExpect(status().isForbidden());
  call(governor,get("/api/v1/community/governance/cases/"+r.path("caseId").asText()),403);
  mvc.perform(get("/api/v1/me/community/reports")).andExpect(status().isUnauthorized());
 }
 @Test void archivedSectionsRemainReportableButDraftsAndDisabledUsersDoNot()throws Exception {
  long author=account("LEARNER"),reader=account("LEARNER");var p=publishPost(author);
  db.update("UPDATE community_sections SET lifecycle='ARCHIVED' WHERE id=?",p.path("section").path("id").asText());
  var data=input("RESOURCE",p.path("id").asText(),p.path("revisionId").asText());report(reader,data,UUID.randomUUID().toString(),201);
  db.update("UPDATE content_resources SET visibility_status='DRAFT' WHERE id=?",p.path("id").asText());report(reader,data,UUID.randomUUID().toString(),404);
  db.update("UPDATE sys_users SET status='DISABLED' WHERE id=?",reader);call(reader,get("/api/v1/me/community/reports"),401);
 }
 @Test void invalidPaginationAndPayloadLeaveNoPartialRows()throws Exception {
  long a=account("LEARNER");var p=publishPost(a);long before=sql.count("SELECT COUNT(*) FROM community_reports");
  report(a,input("UNKNOWN",p.path("id").asText(),p.path("revisionId").asText()),UUID.randomUUID().toString(),400);
  var invalid=new HashMap<>(input("RESOURCE",p.path("id").asText(),p.path("revisionId").asText()));invalid.put("reporterId",Long.toString(a));report(a,invalid,UUID.randomUUID().toString(),400);
  call(a,get("/api/v1/me/community/reports").param("pageSize","101"),400);
  assertThat(sql.count("SELECT COUNT(*) FROM community_reports")).isEqualTo(before);
 }
 @Test void rawNulAtDescriptionBoundaryMustNotDisappearDuringNormalization()throws Exception {
  long actor=account("LEARNER");var p=publishPost(actor);long before=sql.count("SELECT COUNT(*) FROM community_reports");
  var data=new HashMap<>(input("RESOURCE",p.path("id").asText(),p.path("revisionId").asText()));
  data.put("description",String.valueOf((char)0)+"boundary"+(char)0);
  report(actor,data,UUID.randomUUID().toString(),400);
  assertThat(sql.count("SELECT COUNT(*) FROM community_reports")).isEqualTo(before);
 }
}
