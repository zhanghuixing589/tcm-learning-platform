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
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

@SpringBootTest(properties="tcm.jobs.enabled=false") @AutoConfigureMockMvc @Transactional
class CommunityTopicIntegrationTest {
 @Autowired MockMvc mvc; @Autowired JdbcTemplate db; @Autowired ContentSupport sql; @Autowired ObjectMapper json;
 long account(String role) {long id=sql.insert("INSERT INTO sys_users(username,password_hash,nickname) VALUES(?,'test','话题测试')","topic_"+UUID.randomUUID());db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code=?",id,role);return id;}
 JsonNode call(long actor,MockHttpServletRequestBuilder request,int expected)throws Exception {
  var permissions=db.queryForList("SELECT p.code FROM sys_permissions p JOIN sys_role_permissions rp ON rp.permission_id=p.id JOIN sys_user_roles ur ON ur.role_id=rp.role_id WHERE ur.user_id=?",String.class,actor).stream().map(SimpleGrantedAuthority::new).toList();
  return json.readTree(mvc.perform(request.with(user(Long.toString(actor)).authorities(permissions))).andExpect(status().is(expected)).andReturn().getResponse().getContentAsByteArray()).path("data");
 }
 MockHttpServletRequestBuilder body(MockHttpServletRequestBuilder request,Object value)throws Exception{return request.contentType("application/json").content(json.writeValueAsBytes(value));}
 Map<String,Object> input(String name){return Map.of("name",name,"kind","SUBJECT","description","真实主题简介","sortOrder",10,"active",true);}
 @Test void publishedTopicsPersistAndFilteringUsesPublicationPointer()throws Exception {
  long admin=account("ADMIN"),author=account("LEARNER");
  String topic=call(admin,body(post("/api/v1/admin/community/topics"),input("标签闭环"+UUID.randomUUID())),201).path("id").asText();
  String section=db.queryForObject("SELECT CAST(id AS CHAR) FROM community_sections WHERE code='purpose-discussion'",String.class);
  var data=Map.of("sectionId",section,"title","标签讨论","body","真实正文","topicIds",List.of(topic,topic));
  var published=call(author,body(post("/api/v1/posts").header("Idempotency-Key",UUID.randomUUID().toString()),data),201);
  assertThat(published.path("topics").size()).isEqualTo(1);
  String resource=published.path("id").asText();
  assertThat(call(author,get("/api/v1/posts").param("topicId",topic),200).path("total").asInt()).isEqualTo(1);
  var stats=call(author,get("/api/v1/community/topics/"+topic+"/summary"),200);
  assertThat(stats.path("postCount").asInt()).isEqualTo(1);assertThat(stats.path("participantCount").asInt()).isEqualTo(1);
  call(author,body(post("/api/v1/posts/"+resource+"/comments").header("Idempotency-Key",UUID.randomUUID().toString()),Map.of("body","作者自己的评论")),201);
  assertThat(call(author,get("/api/v1/community/topics/"+topic+"/summary"),200).path("participantCount").asInt()).isEqualTo(1);
  long commenter=account("LEARNER");
  call(commenter,body(post("/api/v1/posts/"+resource+"/comments").header("Idempotency-Key",UUID.randomUUID().toString()),Map.of("body","另一位学习者的评论")),201);
  assertThat(call(author,get("/api/v1/community/topics/"+topic+"/summary"),200).path("participantCount").asInt()).isEqualTo(2);
  db.update("UPDATE content_resources SET visibility_status='SUSPENDED' WHERE id=?",resource);
  assertThat(call(author,get("/api/v1/posts").param("topicId",topic),200).path("total").asInt()).isZero();
  assertThat(call(author,get("/api/v1/community/topics/"+topic+"/summary"),200).path("postCount").asInt()).isZero();
 }
 @Test void articleTopicsRemainPrivateUntilApprovalAndRevisionInheritsThem()throws Exception {
  long admin=account("ADMIN"),author=account("CONTRIBUTOR"),reader=account("LEARNER");
  long reviewer=account("LEARNER");
  long reviewRole=sql.insert("INSERT INTO sys_roles(code,name) VALUES(?,'话题审核测试')","TOPIC_REVIEW_"+UUID.randomUUID().toString().substring(0,8));
  db.update("INSERT INTO sys_role_permissions(role_id,permission_id) SELECT ?,id FROM sys_permissions WHERE code='community:article:history'",reviewRole);
  db.update("INSERT INTO sys_user_roles(user_id,role_id) VALUES(?,?)",reviewer,reviewRole);
  String topic=call(admin,body(post("/api/v1/admin/community/topics"),input("文章标签"+UUID.randomUUID())),201).path("id").asText();
  String section=db.queryForObject("SELECT CAST(id AS CHAR) FROM community_sections WHERE code='purpose-insights'",String.class);
  var draft=call(author,body(post("/api/v1/me/articles").header("Idempotency-Key",UUID.randomUUID().toString()),Map.of("title","文章标签","body","真实学习心得","sectionId",section,"topicIds",List.of(topic))),201);
  assertThat(draft.path("latestRevision").path("topics").size()).isEqualTo(1);
  assertThat(call(reader,get("/api/v1/posts").param("topicId",topic),200).path("total").asInt()).isZero();
  String resource=draft.path("id").asText(),path="/api/v1/me/articles/"+resource;
  var lock=Map.of("baseRevisionId",draft.path("revisionId").asText(),"lockVersion",draft.path("lockVersion").asInt());
  call(author,body(post(path+"/submit").header("Idempotency-Key",UUID.randomUUID().toString()),lock),200);
  call(author,body(patch(path),Map.of("title","不应改写","body","冻结正文","baseRevisionId",draft.path("revisionId").asText(),"lockVersion",draft.path("lockVersion").asInt()+1,"topicIds",List.of())),409);
  String task=db.queryForObject("SELECT CAST(id AS CHAR) FROM review_tasks WHERE revision_id=?",String.class,draft.path("revisionId").asText());
  call(reviewer,body(post("/api/v1/reviews/"+task+"/decisions"),Map.of("lockVersion",0,"decision","APPROVED","note","旧入口已暂停")),409);
  // Historical publication fixture only; no new legacy approval is allowed by the API.
  CommunityArticleFixtures.historicalDecisionFixture(db,reviewer,task,"APPROVED");
  assertThat(call(reader,get("/api/v1/posts").param("topicId",topic),200).path("total").asInt()).isEqualTo(1);
  var current=call(author,get(path),200);
  var revised=call(author,body(post(path+"/revise").header("Idempotency-Key",UUID.randomUUID().toString()),Map.of("baseRevisionId",current.path("revisionId").asText(),"lockVersion",current.path("lockVersion").asInt())),200);
  assertThat(revised.path("latestRevision").path("topics").size()).isEqualTo(1);
  call(author,body(patch(path),Map.of("title","文章标签","body","真实学习心得","baseRevisionId",revised.path("revisionId").asText(),"lockVersion",revised.path("lockVersion").asInt(),"topicIds",List.of())),200);
  assertThat(call(reader,get("/api/v1/posts/"+resource),200).path("topics").size()).isEqualTo(1);
 }
 @Test void archivedTopicsCannotBeNewlySelectedButOldClientsRetainThem()throws Exception {
  long admin=account("ADMIN"),author=account("LEARNER");String name="归档选择"+UUID.randomUUID();
  String topic=call(admin,body(post("/api/v1/admin/community/topics"),input(name)),201).path("id").asText();
  String section=db.queryForObject("SELECT CAST(id AS CHAR) FROM community_sections WHERE code='purpose-discussion'",String.class);
  var payload=new HashMap<String,Object>(Map.of("sectionId",section,"title","保留标签","body","正文","topicIds",List.of(topic)));
  var published=call(author,body(post("/api/v1/posts").header("Idempotency-Key",UUID.randomUUID().toString()),payload),201);
  var archive=new HashMap<String,Object>(input(name));archive.put("active",false);archive.put("lockVersion",0);
  call(admin,body(patch("/api/v1/admin/community/topics/"+topic),archive),200);
  call(author,body(post("/api/v1/posts").header("Idempotency-Key",UUID.randomUUID().toString()),payload),409);
  var edit=Map.of("baseRevisionId",published.path("revisionId").asText(),"lockVersion",0,"title","保留标签","body","兼容旧客户端正文");
  var revised=call(author,body(post("/api/v1/posts/"+published.path("id").asText()+"/revisions").header("Idempotency-Key",UUID.randomUUID().toString()),edit),201);
  assertThat(revised.path("topics").get(0).path("active").asBoolean()).isFalse();
  payload.put("topicIds",List.of("1","2","3","4","5","6"));
  call(author,body(post("/api/v1/posts").header("Idempotency-Key",UUID.randomUUID().toString()),payload),400);
  assertThat(cn.tcm.platform.community.application.CommunitySourceHash.canonicalTopics(new HashMap<>(Map.of("body","old")),null))
    .isEqualTo(cn.tcm.platform.community.application.CommunitySourceHash.canonical(Map.of("body","old")));
 }
 @Test void onlyFivePurposesAreListedAndLegacySectionsRemainReadOnly()throws Exception {
  long reader=account("LEARNER");var purposes=call(reader,get("/api/v1/community/purposes"),200);
  assertThat(purposes.size()).isEqualTo(5);
  assertThat(purposes.findValuesAsText("name")).containsExactly("知识讨论","学习心得","资源分享","学习求助","文化随谈");
  var listed=call(reader,get("/api/v1/community/sections"),200);
  assertThat(listed.findValuesAsText("name")).containsExactly("知识讨论","学习心得","资源分享","学习求助","文化随谈");
  assertThat(listed.findValuesAsText("code")).doesNotContain("basics","formulas","study");
  assertThat(listed.findValues("writable")).allMatch(JsonNode::asBoolean);
  String oldId=db.queryForObject("SELECT CAST(id AS CHAR) FROM community_sections WHERE code='formulas'",String.class);
  var archived=call(reader,get("/api/v1/community/sections/"+oldId),200);
  assertThat(archived.path("writable").asBoolean()).isFalse();
  assertThat(archived.path("capabilities").path("canPost").asBoolean()).isFalse();
  assertThat(archived.path("lifecycle").asText()).isEqualTo("ARCHIVED");
  call(reader,body(post("/api/v1/posts").header("Idempotency-Key",UUID.randomUUID().toString()),
    Map.of("sectionId",oldId,"title","旧分区不再接收发布","body","保留旧内容但不允许新增。")),409);
  assertThat(call(reader,get("/api/v1/community/sections").param("parentId",oldId),200).size()).isZero();
  assertThat(db.queryForObject("SELECT name FROM community_sections WHERE code='formulas'",String.class)).isEqualTo("方剂学习");
  mvc.perform(get("/api/v1/community/purposes")).andExpect(status().isUnauthorized());
 }
 @Test void onlyTopicManagersCanWriteAndKnowledgeTagsRemainIndependent()throws Exception {
  long admin=account("ADMIN"),reader=account("LEARNER"),writer=account("CONTRIBUTOR");
  long knowledgeOnly=account("LEARNER");long role=sql.insert("INSERT INTO sys_roles(code,name) VALUES(?,'测试知识目录管理员')","TOPIC_TEST_"+UUID.randomUUID().toString().replace("-","").substring(0,12));
  db.update("INSERT INTO sys_role_permissions(role_id,permission_id) SELECT ?,id FROM sys_permissions WHERE code='knowledge:taxonomy:manage'",role);
  db.update("INSERT INTO sys_user_roles(user_id,role_id) VALUES(?,?)",knowledgeOnly,role);
  call(knowledgeOnly,get("/api/v1/admin/community/topics"),403);
  call(reader,get("/api/v1/admin/community/topics"),403);call(writer,body(post("/api/v1/admin/community/topics"),input("无权限话题")),403);
  long before=sql.count("SELECT COUNT(*) FROM content_tags");String name="主题 "+UUID.randomUUID();var created=call(admin,body(post("/api/v1/admin/community/topics"),input(name)),201);
  call(reader,body(patch("/api/v1/admin/community/topics/"+created.path("id").asText()),input(name)),403);
  assertThat(created.path("name").asText()).isEqualTo(name);assertThat(sql.count("SELECT COUNT(*) FROM content_tags")).isEqualTo(before);
  var page=call(reader,get("/api/v1/community/topics").param("q",name).param("pageSize","1"),200);assertThat(page.path("total").asInt()).isEqualTo(1);assertThat(page.path("items").get(0).has("postCount")).isFalse();
  assertThat(call(admin,get("/api/v1/admin/community/topics").param("q",name),200).path("total").asInt()).isEqualTo(1);
 }
 @Test void normalizationArchivalAndConcurrentUpdatesPreserveTopicIdentity()throws Exception {
  long admin=account("ADMIN"),reader=account("LEARNER");String suffix=UUID.randomUUID().toString();
  var topic=call(admin,body(post("/api/v1/admin/community/topics"),input("ＴＡＧ　"+suffix)),201);String id=topic.path("id").asText();
  call(admin,body(post("/api/v1/admin/community/topics"),input("tag "+suffix)),409);
  mvc.perform(body(post("/api/v1/admin/community/topics"),input("tag "+suffix)).with(user(Long.toString(admin)))).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TOPIC_NAME_CONFLICT"));
  var patch=new HashMap<String,Object>(input("更新 "+suffix));patch.put("lockVersion",0);patch.put("active",false);patch.put("kind","OBJECT");
  var updated=call(admin,body(patch("/api/v1/admin/community/topics/"+id),patch),200);assertThat(updated.path("lockVersion").asInt()).isEqualTo(1);
  call(admin,body(patch("/api/v1/admin/community/topics/"+id),patch),409);
  mvc.perform(body(patch("/api/v1/admin/community/topics/"+id),patch).with(user(Long.toString(admin)))).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TOPIC_VERSION_CONFLICT"));
  assertThat(call(reader,get("/api/v1/community/topics/"+id),200).path("active").asBoolean()).isFalse();
  assertThat(call(reader,get("/api/v1/community/topics").param("q",suffix),200).path("total").asInt()).isZero();
  assertThat(call(admin,get("/api/v1/admin/community/topics").param("q",suffix),200).path("total").asInt()).isEqualTo(1);
 }
 @Test void validatesKindsNamesPagingAndMissingIds()throws Exception {
  long admin=account("ADMIN"),reader=account("LEARNER");var invalid=new HashMap<String,Object>(input("test"));invalid.put("kind","INVALID");call(admin,body(post("/api/v1/admin/community/topics"),invalid),400);
  call(admin,body(post("/api/v1/admin/community/topics"),input("　 ")),400);
  call(admin,body(post("/api/v1/admin/community/topics"),input("x".repeat(65))),400);
  call(admin,body(post("/api/v1/admin/community/topics"),input("İ".repeat(64))),400);
  call(reader,get("/api/v1/community/topics").param("page","0"),400);
  call(reader,get("/api/v1/community/topics").param("kind","INVALID"),400);
  call(reader,get("/api/v1/community/topics/999999999"),404);
 }
}
