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
 @Test void combinedInteractionFilterPaginatesAndReadsOnlyOwnerSnapshot()throws Exception{
  long owner=actor(),other=actor();
  String base="/api/v1/me/notifications",group="COMMENTS_MENTIONS";
  for(long recipient:new long[]{owner,other}){
   for(String sub:new String[]{"COMMENTS","MENTIONS","REACTIONS"}){
    db.update("UPDATE user_notifications SET category='INTERACTION',subcategory=? WHERE id=?",sub,notification(recipient,"/"));
   }
  }
  call(owner,get(base).param("category","SYSTEM").param("subcategory",group),400);
  var page=call(owner,get(base).param("category","INTERACTION").param("subcategory",group).param("pageSize","1"),200);
  assertThat(page.path("total").asInt()).isEqualTo(2);
  assertThat(page.path("items").size()).isOne();
  db.update("UPDATE user_notifications SET category='INTERACTION',subcategory='COMMENTS' WHERE id=?",notification(owner,"/"));
  var body=json.writeValueAsBytes(java.util.Map.of("category","INTERACTION","subcategory",group,"snapshot",page.path("snapshot").asText()));
  for(int i=0;i<2;i++)call(owner,post(base+"/read-all").contentType("application/json").content(body),200);
  assertThat(db.queryForList("SELECT subcategory FROM user_notifications WHERE user_id=? AND read_at IS NOT NULL",String.class,owner)).containsExactlyInAnyOrder("COMMENTS","MENTIONS");
  assertThat(db.queryForObject("SELECT COUNT(*) FROM user_notifications WHERE user_id=? AND read_at IS NOT NULL",Integer.class,other)).isZero();
 }
 @Test void announcementAcknowledgementIsPrivateVersionedAndIndependentOfRead()throws Exception{
  long owner=actor(),other=actor();
  String base="/api/v1/me/notifications";
  long notice=sql.insert("""
    INSERT INTO user_notifications(user_id,event_key,kind,title,body,priority,requires_ack,announcement_version_id)
    VALUES(?,'fixture-v1','EMERGENCY_MAINTENANCE','maintenance','original text','URGENT',1,901)
    """,owner);
  String path=base+"/"+notice+"/acknowledge";
  var page=call(owner,get(base).param("category","SYSTEM").param("subcategory","ANNOUNCEMENTS"),200);
  assertThat(page.path("total").asInt()).isOne();
  call(owner,post(base+"/read-all").contentType("application/json").content(json.writeValueAsBytes(java.util.Map.of("snapshot",page.path("snapshot").asText()))),200);
  assertThat(call(owner,get(base+"/urgent"),200).get(0).path("acknowledgedAt").isNull()).isTrue();
  for(int version:new int[]{0,902,901}){
   var request=post(path).contentType("application/json").content(json.writeValueAsBytes(java.util.Map.of("announcementVersionId",""+version)));
   call(owner,request,version==0?400:version==902?409:200);
  }
  var ack=post(path).contentType("application/json").content(json.writeValueAsBytes(java.util.Map.of("announcementVersionId","901")));
  call(other,ack,404);
  var first=call(owner,get(base+"/"+notice),200).path("acknowledgedAt");
  assertThat(first.isTextual()).isTrue();
  assertThat(call(owner,ack,200).path("acknowledgedAt")).isEqualTo(first);
  assertThat(call(owner,get(base+"/urgent"),200).size()).isZero();
  long correction=sql.insert("""
    INSERT INTO user_notifications(user_id,event_key,kind,title,body,priority,requires_ack,announcement_version_id,correction_of_version_id)
    VALUES(?,'fixture-v2','ANNOUNCEMENT','corrected','replacement','URGENT',1,902,901)
    """,owner);
  var current=call(owner,get(base+"/"+correction),200);
  assertThat(current.path("acknowledgedAt").isNull()).isTrue();
  assertThat(current.path("priority").asText()).isEqualTo("IMPORTANT");
  db.update("UPDATE user_notifications SET withdrawn_at=UTC_TIMESTAMP(3) WHERE id=?",notice);
  assertThat(call(owner,get(base+"/"+notice),200).toString()).doesNotContain("original text","maintenance");
  call(owner,ack,409);
 }
 @Test void unauthorizedTaskDoesNotExposeDetails() throws Exception {
  long owner=actor();
  long notice=sql.insert("""
    INSERT INTO user_notifications(user_id,event_key,kind,title,body,relative_path)
    VALUES(?,'science-case-assigned:424242','SCIENCE_REVIEW_ASSIGNED','internal task','private basis','/reviews/424242')
    """,owner);
  String base="/api/v1/me/notifications";
  for(var response:java.util.List.of(call(owner,get(base).param("subcategory","TASKS"),200),
          call(owner,get(base+"/"+notice),200),call(owner,put(base+"/"+notice+"/read"),200))){
    assertThat(response.toString()).contains("UNAVAILABLE").doesNotContain("internal task","private basis","424242");
  }
 }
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
