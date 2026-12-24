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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import cn.tcm.platform.messaging.application.DirectMessageService;
import cn.tcm.platform.messaging.application.DirectMessageTypes.Send;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties={"tcm.jobs.enabled=false","tcm.governance.reminders-enabled=false"}) @AutoConfigureMockMvc @Transactional
class MessageOperationsIntegrationTest {
 @Autowired DirectMessageService chat;

 @Test
 @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="TCM_M11",matches="1")
 @Transactional(propagation=org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
 void mixedTrafficAndRecovery() throws Exception {
  assertThat(db.queryForObject("SELECT DATABASE()",String.class))
      .matches("qa_q0_[a-f0-9]{32}").isEqualTo(System.getenv("TCM_QA_TEST_SCHEMA"));
  long a=actor(),b=actor(),owner=admin();
  db.update("INSERT INTO user_follows(follower_id,followed_id) VALUES(?,?),(?,?)",a,b,b,a);
  long thread=Long.parseLong(chat.open(a,b,UUID.randomUUID().toString()).id());
  List<Long> targets=new ArrayList<>(List.of(a,b));
  while(targets.size()<105) targets.add(actor());
  String ids=String.join(",",targets.stream().map(Object::toString).toList());
  String draft=payload(a).replace("IMPORTANT","NORMAL").replace("true","false")
      .replace("\"targets\":\""+a+"\"","\"targets\":\""+ids+"\"");
  long v=send(owner,"announcements",draft,200).get("id").asLong();
  String path="announcements/"+v+"/";
  send(owner,path+"submit","{\"lockVersion\":1}",200);
  List<String> expected=new CopyOnWriteArrayList<>();
  for(long user:List.of(a,b)) expected.add(write(user,thread,"warmup"));
  var pool=Executors.newFixedThreadPool(3);
  var start=new CyclicBarrier(3);
  List<Long> samples=new CopyOnWriteArrayList<>();
  try {
   List<Future<?>> jobs=new ArrayList<>();
   for(long user:List.of(a,b)) jobs.add(pool.submit(()->{
    start.await(15,TimeUnit.SECONDS);
    for(int i=0;i<24;i++){
     long begin=System.nanoTime();
     expected.add(write(user,thread,"sample-"+i));
     samples.add(System.nanoTime()-begin);
    }
    return System.nanoTime();
   }));
   send(owner,path+"publish","{\"lockVersion\":2}",200);
   long begin=System.nanoTime();
   var delivery=pool.submit(()->{
    start.await(15,TimeUnit.SECONDS);
    worker.dispatch(v);
    assertThat(sql.count("SELECT COUNT(*) FROM message_delivery_targets WHERE version_id=? AND state='PENDING'",v)).isEqualTo(5);
    long resume=System.nanoTime();
    worker.dispatch(v);
    return System.nanoTime()-resume;
   });
   for(var job:jobs) job.get(120,TimeUnit.SECONDS);
   long elapsed=System.nanoTime()-begin;
   long drain=delivery.get(120,TimeUnit.SECONDS);
   worker.dispatch(v);
   assertThat(db.queryForList("SELECT user_id FROM user_notifications WHERE announcement_version_id=?",Long.class,v))
       .containsExactlyInAnyOrderElementsOf(targets);
   assertThat(expected).hasSize(50).doesNotHaveDuplicates();
   assertThat(db.queryForList("SELECT id FROM dm_messages WHERE conversation_id=?",String.class,thread))
       .containsExactlyInAnyOrderElementsOf(expected);
   for(long user:List.of(a,b)){
    Long cursor=null;
    List<String> seen=new ArrayList<>();
    do {
     var page=chat.history(user,thread,cursor,7);
     page.items().forEach(item->seen.add(item.id()));
     assertThat(seen.size()).isLessThanOrEqualTo(50);
     cursor=page.hasMore()?Long.valueOf(page.nextBeforeSeq()):null;
    } while(cursor!=null);
    assertThat(seen).containsExactlyInAnyOrderElementsOf(expected);
   }
   var plan=db.queryForMap("EXPLAIN SELECT id FROM dm_messages WHERE conversation_id=? AND seq_no<? ORDER BY seq_no DESC LIMIT 8",thread,44);
   samples.sort(Long::compare);
   System.out.printf(java.util.Locale.ROOT,
       "M11 n=%d elapsedMs=%.2f msg/s=%.2f p50/95/99Ms=%.2f/%.2f/%.2f drainMs=%.2f index=%s type=%s rows=%s%n",
       samples.size(),elapsed/1e6,48e9/elapsed,samples.get(23)/1e6,samples.get(45)/1e6,samples.get(47)/1e6,
       drain/1e6,plan.get("key"),plan.get("type"),plan.get("rows"));
  } finally {
   pool.shutdownNow();
   assertThat(pool.awaitTermination(30,TimeUnit.SECONDS)).isTrue();
  }
 }

 private String write(long user,long thread,String body){
  String key=UUID.randomUUID().toString();
  return chat.send(user,thread,key,new Send(key,"TEXT",body)).id();
 }
 @Autowired MockMvc mvc; @Autowired JdbcTemplate db; @Autowired ContentSupport sql; @Autowired ObjectMapper json;
 long actor(){return sql.insert("INSERT INTO sys_users(username,password_hash,nickname) VALUES(?,'unused','Notification test')","notice_"+UUID.randomUUID());}
 JsonNode call(long actor,MockHttpServletRequestBuilder request,int expected)throws Exception{return json.readTree(mvc.perform(request.with(user(Long.toString(actor)))).andExpect(status().is(expected)).andReturn().getResponse().getContentAsByteArray()).path("data");}
 @Autowired cn.tcm.platform.messaging.application.AnnouncementDelivery worker;
 String base="/api/v1/admin/";
 long admin(){long u=actor();db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code='ADMIN'",u);return u;}
 JsonNode send(long u,String path,String data,int expected)throws Exception{
  return call(u,post(base+path).contentType("application/json").header("Idempotency-Key",UUID.randomUUID().toString()).content(data),expected);
 }
 String payload(long u){return """
 {"payload":{"title":"演练","body":"仅隔离","kind":"ANNOUNCEMENT","scope":"USERS","targets":"%d","priority":"IMPORTANT","ack":true}}
 """.formatted(u);}
 @Test void versionedDelivery()throws Exception{
  long a=admin(),b=admin(),u=actor();
  send(u,"announcements",payload(u),403);
  long v=send(a,"announcements",payload(u),200).get("id").asLong();
  String path="announcements/"+v+"/";
  send(a,path+"submit","{\"lockVersion\":1}",200);
  String approval="{\"lockVersion\":2,\"approve\":true,\"reason\":\"通过\"}";
  send(a,path+"review",approval,409);
  send(b,path+"review",approval,200);
  send(a,path+"publish","{\"lockVersion\":3}",200);
  worker.dispatch(v);worker.dispatch(v);
  assertThat(sql.count("SELECT COUNT(*) FROM user_notifications WHERE announcement_version_id=?",v)).isOne();
  assertThat(call(a,get(base+"message-deliveries/"+v),200).get(0).get("success").asLong()).isOne();
  call(u,get(base+"message-deliveries/"+v+"/unconfirmed"),403);
  assertThat(call(a,get(base+"message-deliveries/"+v+"/unconfirmed"),200).size()).isOne();
  send(a,path+"withdraw","{\"lockVersion\":5,\"reason\":\"结束\"}",200);
  worker.dispatch(v);
  assertThat(sql.count("SELECT COUNT(*) FROM user_notifications WHERE announcement_version_id=? AND withdrawn_at IS NULL",v)).isZero();
  call(a,get(base+"message-statistics"),200);
  call(a,get(base+"message-audits"),200);
 }
 @Test void changedVersionAndCancelledSchedule()throws Exception{
  long a=admin(),u=actor();
  String draft=payload(u).replace("IMPORTANT","NORMAL").replace("true","false");
  long v=send(a,"announcements",draft,200).get("id").asLong();
  String path="announcements/"+v+"/";
  send(a,path+"submit","{\"lockVersion\":1}",200);
  long next=send(a,path+"versions",draft.replace("{\"payload","{\"lockVersion\":2,\"payload"),200).get("id").asLong();
  send(a,path+"publish","{\"lockVersion\":2}",409);
  path="announcements/"+next+"/";
  send(a,path+"submit","{\"lockVersion\":1}",200);
  send(a,path+"publish","{\"lockVersion\":2,\"due\":\"2099-01-01T00:00:00Z\"}",200);
  send(a,path+"cancel","{\"lockVersion\":3,\"reason\":\"取消\"}",200);
  worker.dispatch(next);
  assertThat(sql.count("SELECT COUNT(*) FROM message_delivery_targets WHERE version_id=?",next)).isZero();
 }
 @Test void freezeDeduplicateAndCompensate()throws Exception{
  long a=admin(),u=actor(),other=actor();
  String draft=payload(u).replace("IMPORTANT","NORMAL").replace("true","false")
    .replace("\"targets\":\""+u+"\"","\"targets\":\""+u+","+u+","+other+"\"");
  long v=send(a,"announcements",draft,200).get("id").asLong();
  String path="announcements/"+v+"/";
  send(a,path+"submit","{\"lockVersion\":1}",200);
  send(a,path+"publish","{\"lockVersion\":2}",200);
  String event="announcement:"+v+":"+other;
  db.update("INSERT INTO user_notifications(user_id,event_key,kind,title,body) VALUES(?,?,'TEST','fixture','fixture')",other,event);
  for(int i=0;i<6;i++){
   worker.dispatch(v);
   db.update("UPDATE message_delivery_targets SET retry_at=UTC_TIMESTAMP(3)-INTERVAL 1 MINUTE WHERE version_id=?",v);
  }
  assertThat(sql.count("SELECT COUNT(*) FROM message_delivery_targets WHERE version_id=?",v)).isEqualTo(2);
  assertThat(sql.count("SELECT attempts FROM message_delivery_targets WHERE version_id=? AND recipient=?",v,other)).isEqualTo(4);
  assertThat(sql.count("SELECT attempts FROM message_delivery_targets WHERE version_id=? AND recipient=?",v,u)).isOne();
  db.update("DELETE FROM user_notifications WHERE user_id=? AND event_key=?",other,event);
  send(a,"message-deliveries/"+v+"/retry","{\"lockVersion\":4,\"reason\":\"补偿\"}",200);
  worker.dispatch(v);
  assertThat(sql.count("SELECT COUNT(*) FROM user_notifications WHERE announcement_version_id=?",v)).isEqualTo(2);
 }
 @Test void checkPublisherAtDispatchAndBackfillNewRegistrations()throws Exception{
  assertThat(db.queryForObject("SELECT DATABASE()",String.class)).matches("qa_q0_[a-f0-9]{32}").isEqualTo(System.getenv("TCM_QA_TEST_SCHEMA"));
  long a=admin(),b=admin(),u=actor();
  String draft=payload(u).replace("USERS","ALL").replace("\"targets\":\""+u+"\"","\"future\":true,\"targets\":\"\"");
  String review="{\"lockVersion\":2,\"approve\":true,\"reason\":\"通过\"}";
  for(boolean revoke:new boolean[]{true,false}){
   long v=send(a,"announcements",draft,200).get("id").asLong();
   String path="announcements/"+v+"/";
   send(a,path+"submit","{\"lockVersion\":1}",200);
   send(a,path+"review",review,409);
   send(b,path+"review",review,200);
   send(a,path+"publish","{\"lockVersion\":3}",200);
   if(revoke)db.update("DELETE FROM sys_user_roles WHERE user_id=?",a);
   worker.run();
   if(revoke){
    assertThat(sql.count("SELECT COUNT(*) FROM message_delivery_targets WHERE version_id=?",v)).isZero();
    a=admin();
   }else{
    long newer=actor();
    worker.run();worker.run();
    assertThat(sql.count("SELECT COUNT(*) FROM user_notifications WHERE announcement_version_id=? AND user_id=?",v,newer)).isOne();
    send(a,path+"withdraw","{\"lockVersion\":5,\"reason\":\"撤回\"}",200);
    long late=actor();
    worker.run();
    assertThat(sql.count("SELECT COUNT(*) FROM user_notifications WHERE announcement_version_id=? AND user_id=?",v,late)).isZero();
   }
  }
 }
 @Test void ruleAndTemplate()throws Exception{
  long a=admin(),b=admin();
  String path="message-risk-policies";
  var limits=call(a,get(base+path),200).get("limits");
  String body="{\"reason\":\"测试\",\"payload\":"+limits+"}";
  send(a,path,body.replace("\"daily\":10","\"daily\":0"),400);
  long v=send(a,path,body.replace("\"daily\":10","\"daily\":2"),200).get("id").asLong();
  String review="{\"lockVersion\":1,\"approve\":true,\"reason\":\"通过\"}";
  send(a,path+"/"+v+"/review",review,409);
  send(b,path+"/"+v+"/review",review,200);
  assertThat(call(a,get(base+path),200).path("current").path("daily").asInt()).isEqualTo(2);
  path="notification-templates";
  String tpl=payload(a).replace("演练","{topic}").replace("\"title\"","\"code\":\"TEST\",\"title\"");
  send(a,path,tpl.replace("{topic}","{evil}"),400);
  long old=send(a,path,tpl,200).get("id").asLong();
  assertThat(send(a,path+"/"+old+"/rollback",review,200).get("id").asLong()).isGreaterThan(old);
 }
}
