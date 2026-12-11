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
class CommunityRiskPolicyIntegrationTest {
 @Autowired MockMvc mvc;@Autowired JdbcTemplate db;@Autowired ContentSupport sql;@Autowired ObjectMapper json;
 long account(String role){long id=sql.insert("INSERT INTO sys_users(username,password_hash,nickname) VALUES(?,'unused','G3 policy fixture')","g3_policy_"+UUID.randomUUID());db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code=?",id,role);return id;}
 JsonNode call(long actor,MockHttpServletRequestBuilder request,int expected)throws Exception{return json.readTree(mvc.perform(request.with(user(Long.toString(actor)))).andExpect(status().is(expected)).andReturn().getResponse().getContentAsByteArray()).path("data");}
 MockHttpServletRequestBuilder body(MockHttpServletRequestBuilder request,Object input)throws Exception{return request.contentType("application/json").content(json.writeValueAsBytes(input));}
 Map<String,Object> config(){return Map.of("schemaVersion",1,"rules",List.of(Map.ofEntries(Map.entry("id","fixture"),Map.entry("enabled",true),Map.entry("theme","ORDINARY"),Map.entry("targets",List.of("POST","COMMENT")),Map.entry("field","BODY"),Map.entry("any",List.of("fixture phrase")),Map.entry("all",List.of()),Map.entry("exceptions",List.of("quoted rebuttal")),Map.entry("action","HOLD"),Map.entry("reviewClass","ORDINARY"),Map.entry("message","Please wait for ordinary review"))));}
 @Test void administratorOwnsConfigurationAndCreatingDoesNotActivateOrOverwriteTextPolicy()throws Exception{
  long admin=account("ADMIN"),governor=account("COMMUNITY_MODERATOR");var oldText=sql.row("SELECT policy_id,lock_version FROM community_text_policy_heads WHERE id=1");
  var head=call(admin,get("/api/v1/admin/community/governance-policy-head"),200);String key=UUID.randomUUID().toString();var input=Map.of("config",config(),"reason","Controlled fixture policy");
  var first=call(admin,body(post("/api/v1/admin/community/governance-policies").header("Idempotency-Key",key),input),201);var replay=call(admin,body(post("/api/v1/admin/community/governance-policies").header("Idempotency-Key",key),input),201);assertThat(replay.path("policyId").asText()).isEqualTo(first.path("policyId").asText());
  assertThat(call(admin,get("/api/v1/admin/community/governance-policy-head"),200).path("policyId")).isEqualTo(head.path("policyId"));
  call(governor,get("/api/v1/admin/community/governance-policies"),403);call(account("LEARNER"),get("/api/v1/admin/community/governance-policies"),403);
  var activate=Map.of("policyId",first.path("policyId").asText(),"lockVersion",head.path("lockVersion").asInt(),"reason","Activate fixture policy");
  call(admin,body(put("/api/v1/admin/community/governance-policy-head").header("Idempotency-Key",UUID.randomUUID().toString()),activate),200);
  call(admin,body(put("/api/v1/admin/community/governance-policy-head").header("Idempotency-Key",UUID.randomUUID().toString()),activate),409);
  assertThat(sql.row("SELECT policy_id,lock_version FROM community_text_policy_heads WHERE id=1")).isEqualTo(oldText);
 }
 @Test void previewsArePrivateLiteralChecksAndPolicySnapshotsStayUnchanged()throws Exception{
  long admin=account("ADMIN");var p=call(admin,body(post("/api/v1/admin/community/governance-policies").header("Idempotency-Key",UUID.randomUUID().toString()),Map.of("config",config(),"reason","Fixture snapshot")),201);String id=p.path("policyId").asText();
  var result=call(admin,body(post("/api/v1/admin/community/governance-policies/"+id+"/preview"),Map.of("targetKind","POST","title","","body","fixture phrase")),200);assertThat(result.path("disposition").asText()).isEqualTo("HOLD");assertThat(result.path("professionallyVerified").asBoolean()).isFalse();
  call(account("COMMUNITY_MODERATOR"),body(post("/api/v1/admin/community/governance-policies/"+id+"/preview"),Map.of("targetKind","POST","title","","body","fixture phrase")),403);
  assertThat(call(admin,get("/api/v1/admin/community/governance-policies/"+id),200).path("config").toString()).contains("quoted rebuttal");
  call(admin,body(post("/api/v1/admin/community/governance-policies").header("Idempotency-Key",UUID.randomUUID().toString()),Map.of("config",Map.of("schemaVersion",1,"rules",List.of(),"unknown",true),"reason","Invalid configuration")),400);
 }
}
