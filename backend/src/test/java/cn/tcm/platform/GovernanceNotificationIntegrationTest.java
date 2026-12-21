package cn.tcm.platform;

import cn.tcm.platform.content.ContentSupport;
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
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties={"tcm.jobs.enabled=false","tcm.governance.reminders-enabled=false"}) @AutoConfigureMockMvc @Transactional
class GovernanceNotificationIntegrationTest {
 @Autowired MockMvc mvc; @Autowired JdbcTemplate db; @Autowired ContentSupport sql; @Autowired ObjectMapper json;
 long actor(){return sql.insert("INSERT INTO sys_users(username,password_hash,nickname) VALUES(?,'unused','Notification test')","notice_"+UUID.randomUUID());}
 JsonNode call(long actor,MockHttpServletRequestBuilder request,int expected)throws Exception{return json.readTree(mvc.perform(request.with(user(Long.toString(actor)))).andExpect(status().is(expected)).andReturn().getResponse().getContentAsByteArray()).path("data");}
 long notification(long actor,String path){return sql.insert("INSERT INTO user_notifications(user_id,event_key,kind,title,body,relative_path) VALUES(?,?,'TEST','Private result','Recipient only',?)",actor,UUID.randomUUID().toString(),path);}
 @Test void notificationsArePrivateAndReadIsIdempotentWithoutChangingNoticeTime()throws Exception{
  long a=actor(),b=actor(),id=notification(a,"/account/reports");
  var list=call(a,get("/api/v1/me/notifications"),200);assertThat(list.path("total").asInt()).isEqualTo(1);
  assertThat(call(a,get("/api/v1/me/notifications/unread-count"),200).path("count").asInt()).isEqualTo(1);
  var original=call(a,get("/api/v1/me/notifications/"+id),200);assertThat(original.path("readAt").isNull()).isTrue();
  call(b,get("/api/v1/me/notifications/"+id),404);call(b,put("/api/v1/me/notifications/"+id+"/read"),404);
  var first=call(a,put("/api/v1/me/notifications/"+id+"/read"),200);var second=call(a,put("/api/v1/me/notifications/"+id+"/read"),200);
  assertThat(first.path("readAt").asText()).isEqualTo(second.path("readAt").asText());assertThat(first.path("createdAt").asText()).isEqualTo(original.path("createdAt").asText());
  assertThat(call(a,get("/api/v1/me/notifications/unread-count"),200).path("count").asInt()).isZero();
  assertThat(call(b,get("/api/v1/me/notifications"),200).path("total").asInt()).isZero();
  mvc.perform(get("/api/v1/me/notifications")).andExpect(status().isUnauthorized());
 }
 @Test void hiddenAndExpiredRowsAreExcludedFromEveryLegacyRoute() throws Exception {
  long a=actor(), hidden=notification(a,"/account"), expired=notification(a,"/account"), visible=notification(a,"/account");
  db.update("UPDATE user_notifications SET hidden_at=UTC_TIMESTAMP(3) WHERE id=?",hidden);
  db.update("UPDATE user_notifications SET expires_at='2000-01-01' WHERE id=?",expired);
  db.update("UPDATE user_notifications SET requires_ack=1,priority='IMPORTANT' WHERE id=?",visible);
  String base="/api/v1/me/notifications";
  assertThat(call(a,get(base+"/unread-count"),200).path("count").asInt()).isOne();
  assertThat(call(a,get(base).param("status","UNREAD"),200).path("total").asInt()).isOne();
  for (long id : new long[]{hidden,expired}) {
   call(a,get(base+"/"+id),404);
   call(a,put(base+"/"+id+"/read"),404);
  }
  call(a,put(base+"/"+visible+"/read"),200);
  assertThat(call(a,get(base).param("status","READ"),200).path("total").asInt()).isOne();
  assertThat(sql.count("SELECT COUNT(*) FROM user_notifications WHERE user_id=? AND read_at IS NOT NULL AND requires_ack=1",a)).isOne();
  assertThat(sql.count("SELECT COUNT(*) FROM user_notifications WHERE user_id=? AND read_at IS NULL",a)).isEqualTo(2);
 }
 @Test void unsafeLegacyLinksAreNotReturnedAndInvalidFiltersAreRejected()throws Exception{
  long a=actor(),id=notification(a,"//external.invalid/path");
  assertThat(call(a,get("/api/v1/me/notifications/"+id),200).path("relativePath").isNull()).isTrue();
  call(a,get("/api/v1/me/notifications").param("pageSize","101"),400);
  call(a,get("/api/v1/me/notifications").param("status","BOGUS"),400);
  db.update("UPDATE sys_users SET status='DISABLED' WHERE id=?",a);call(a,get("/api/v1/me/notifications"),401);
 }
}
