package cn.tcm.platform;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.messaging.application.DirectMessageService;
import cn.tcm.platform.messaging.domain.DirectText;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;

import static cn.tcm.platform.messaging.application.DirectMessageTypes.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"tcm.messaging.enabled=true","tcm.jobs.enabled=false","tcm.governance.reminders-enabled=false"})
@AutoConfigureMockMvc
@Transactional
class DirectMessageIntegrationTest {
    @Autowired ContentSupport sql;
    @Autowired DirectMessageService service;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    @Autowired cn.tcm.platform.messaging.application.MessageSync sync;
    @Autowired cn.tcm.platform.messaging.application.UnreadService unread;
    @Autowired cn.tcm.platform.messaging.infrastructure.MessageOutbox outbox;

    @Test void socketRejectsUnauthenticatedTicketAndUntrustedOrigin() throws Exception {
        mvc.perform(post("/api/v1/me/messages/socket-ticket")).andExpect(status().isUnauthorized());
        mvc.perform(get("/ws/messages").header("Origin","https://invalid.example")).andExpect(status().isForbidden());
        mvc.perform(get("/ws/messages")).andExpect(status().isUnauthorized());
    }

    @Test void personalCursorSparseReadsAndPendingCounts() throws Exception {
        long a=account(), b=account(), c=open(a,b);
        send(a,c,"initial-1","one");
        assertThat(unread.summary(b)).containsEntry("dmCount",1L).containsEntry("requestCount",1L);
        assertThat(unread.summary(a)).containsEntry("dmCount",0L);
        service.decide(b,pending(b),"decision-1",new Decision(0L,null),true);
        assertThat(unread.summary(b)).containsEntry("dmCount",1L).containsEntry("requestCount",0L);
        send(a,c,"another-1","two");
        send(a,c,"another-2","three");
        long before=sync.head(a);
        String url="/api/v1/me/conversations/"+c+"/read";
        String body="{\"visibleRanges\":[{\"from\":\"3\",\"to\":\"3\"}]}";
        mvc.perform(put(url).with(user(""+account())).contentType("application/json").content(body))
                .andExpect(status().isNotFound());
        for(int i=0;i<2;i++) mvc.perform(put(url).with(user(""+b)).contentType("application/json").content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.readThroughSeq").value("0"));
        mvc.perform(put(url).with(user(""+b)).contentType("application/json").content("{\"readThroughSeq\":\"4\"}"))
                .andExpect(status().isBadRequest());
        assertThat(sync.head(a)).isEqualTo(before);
        assertThat(sync.head(b)).isEqualTo(5);
        assertThat(unread.summary(b)).containsEntry("dmCount",2L);
        assertThat(sync.pull(b,0,2)).containsEntry("hasMore",true).containsEntry("nextCursor","2");
        assertThat(sync.pull(b,4,10).get("events").toString()).contains("SELF_READ_SYNC").doesNotContain("contentText");
        mvc.perform(put(url).with(user(""+b)).contentType("application/json").content("{\"readThroughSeq\":\"2\",\"manualUnread\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.readThroughSeq").value("3"));
        assertThat(unread.summary(b)).containsEntry("dmCount",0L).containsEntry("manualUnread",java.util.List.of(""+c));
        send(a,c,"another-3","four");
        sql.db.update("UPDATE dm_participants SET mute_forever=1 WHERE user_id=?",b);
        assertThat(unread.summary(b)).containsEntry("dmCount",0L);
        service.block(b,a,true);
        assertThat(unread.summary(b).get("conversations")).isEqualTo(Map.of());
        mvc.perform(get("/api/v1/me/messages/sync?cursor=999").with(user(""+b))).andExpect(status().isGone());
        mvc.perform(get("/api/v1/me/messages/sync?cursor=-1").with(user(""+b))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/me/messages/unread-summary")).andExpect(status().isUnauthorized());
    }

    @Test void legacyNotificationAndLeaseFencing() {
        long b=account();
        sql.db.update("INSERT INTO user_notifications(user_id,event_key,kind,title,body) VALUES(?,?,'TEST','t','b')",b,UUID.randomUUID().toString());
        assertThat(unread.summary(b)).containsEntry("notificationCount",1L);
        assertThat(sync.head(b)).isOne();
        sql.db.update("UPDATE user_notifications SET read_at=UTC_TIMESTAMP(3) WHERE user_id=?",b);
        assertThat(unread.summary(b)).containsEntry("notificationCount",0L);
        assertThat(sync.head(b)).isEqualTo(2);
        assertThat(sql.count("SELECT COUNT(*) FROM message_outbox_events WHERE recipient_id=?",b)).isEqualTo(2);
        var old=outbox.claim(b);
        assertThat(old.hint().owner()).isEqualTo(b);
        sql.db.update("UPDATE message_outbox_events SET lease_until=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND WHERE id=?",old.id());
        var renewed=outbox.claim(b);
        assertThat(renewed.id()).isEqualTo(old.id());
        assertThat(outbox.finish(old,true)).isFalse();
        assertThat(outbox.finish(renewed,true)).isTrue();
        var failed=outbox.claim(b);
        sql.db.update("UPDATE message_outbox_events SET attempt_count=6 WHERE id=?",failed.id());
        assertThat(outbox.finish(failed,false)).isTrue();
        assertThat(outbox.requeue(failed.id())).isTrue();
        assertThat(outbox.requeue(failed.id())).isFalse();
        sql.db.update("DELETE FROM message_outbox_events WHERE id=?",old.id());
        sql.db.update("DELETE FROM message_sync_events WHERE user_id=? AND user_seq=1",b);
        assertThatThrownBy(()->sync.pull(b,0,10)).isInstanceOfSatisfying(ApiException.class,e->assertThat(e.status).isEqualTo(410));
    }

    @Autowired cn.tcm.platform.messaging.application.ChatActions chat;
    @Autowired cn.tcm.platform.messaging.application.ChatImages images;
    @Autowired cn.tcm.platform.messaging.application.ChatExpiry expiry;

    @Test void visibilityRecallAndPersonalBoundaries() {
        long a=account(),b=account(),x=account(),c=open(a,b),d=open(a,x);
        follow(b,a);
        follow(x,a);
        Message first=send(a,c,"first-001","first");
        long id=Long.parseLong(first.id());
        assertThatThrownBy(()->chat.search(x,c,"",null,null,"",null)).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->chat.recall(b,id,0L)).isInstanceOf(ApiException.class);
        Send reply=new Send("reply-001","TEXT","answer",null,first.id());
        assertThatThrownBy(()->service.send(a,d,"reply-001",reply)).isInstanceOf(ApiException.class);
        assertThat(service.send(b,c,"reply-001",reply).quote().text()).isEqualTo("first");
        assertThat(chat.search(b,c,"irs",null,null,"TEXT",null)).hasSize(1);
        assertThat(chat.recall(a,id,0L).contentText()).isNull();
        assertThat(chat.reedit(a,id)).isEqualTo("first");
        assertThatThrownBy(()->chat.reedit(b,id)).isInstanceOf(ApiException.class);
        var items=service.history(b,c,null,10).items();
        assertThat(items.get(0).reeditUntil()).isNull();
        assertThat(items.get(1).quote().status()).isEqualTo("RECALLED");
        assertThat(unread.summary(b)).containsEntry("dmCount",0L);
        assertThat(chat.search(b,c,"first",null,null,"",null)).isEmpty();
        sql.db.update("UPDATE dm_messages SET purge_after_at=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND WHERE id=?",id);
        assertThatThrownBy(()->chat.reedit(a,id)).isInstanceOf(ApiException.class);
        expiry.purge();
        assertThat(sql.count("SELECT COUNT(*) FROM dm_messages WHERE id=? AND content_text IS NOT NULL",id)).isZero();
        var last=send(a,c,"first-002","last");
        chat.clear(b,c,"2",false);
        assertThat(service.history(b,c,null,10).items()).containsExactly(last);
        assertThat(service.history(a,c,null,10).items()).hasSize(3);
        sql.db.update("UPDATE dm_messages SET created_at=UTC_TIMESTAMP(3)-INTERVAL 121 SECOND WHERE id=?",last.id());
        assertThatThrownBy(()->chat.recall(a,Long.parseLong(last.id()),0L)).isInstanceOf(ApiException.class);
        chat.clear(b,c,"3",true);
        assertThat(service.recent(b,1,10)).isEmpty();
        send(a,c,"first-003","new");
        assertThat(service.recent(b,1,10)).hasSize(1);
    }

    @Test void privateImagesAndIndependentForwardReceipts() throws Exception {
        long a=account(),b=account(),x=account(),c=open(a,b),d=open(a,x);
        follow(b,a);
        follow(x,a);
        send(a,d,"dest-001","target");
        var bytes=new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(4,4,1),"png",bytes);
        assertThatThrownBy(()->images.upload(a,png(new byte[8]))).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->images.upload(a,png(new byte[10485761]))).isInstanceOf(ApiException.class)
                .extracting("status").isEqualTo(413);
        var expired=images.upload(a,png(bytes.toByteArray())).get("attachmentId");
        sql.db.update("UPDATE dm_attachments SET expires_at=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND WHERE id=?",expired);
        expiry.purge();
        assertThat(sql.count("SELECT COUNT(*) FROM dm_attachments WHERE id=?",expired)).isZero();
        String attachment=images.upload(a,png(java.util.Arrays.copyOf(bytes.toByteArray(),10485760))).get("attachmentId").toString();
        var cmd=new Send("image-001","IMAGE",null,attachment,null);
        assertThatThrownBy(()->service.send(b,c,"image-001",cmd)).isInstanceOf(ApiException.class);
        var image=service.send(a,c,"image-001",cmd);
        long file=Long.parseLong(attachment);
        assertThat(images.load(b,file).bytes()).hasSize(10485760);
        assertThatThrownBy(()->images.load(x,file)).isInstanceOf(ApiException.class);
        var batch=new Forward(java.util.List.of(image.id()),java.util.List.of(""+d),"note");
        assertThat(chat.forward(a,"batch-001",batch)).allMatch(Outcome::success).hasSize(2);
        assertThat(chat.forward(a,"batch-001",batch)).allMatch(Outcome::success);
        var history=service.history(x,d,null,10).items();
        assertThat(history).hasSize(3);
        long copy=Long.parseLong(history.get(1).attachmentId());
        assertThat(copy).isNotEqualTo(file);
        chat.remove(b,Long.parseLong(image.id()));
        assertThatThrownBy(()->images.load(b,file)).isInstanceOf(ApiException.class);
        chat.recall(a,Long.parseLong(image.id()),0L);
        assertThatThrownBy(()->images.load(a,file)).isInstanceOf(ApiException.class);
        assertThat(images.load(x,copy).mime()).isEqualTo("image/png");
    }

    private org.springframework.mock.web.MockMultipartFile png(byte[] data) {
        return new org.springframework.mock.web.MockMultipartFile("file","a.png","image/png",data);
    }

    @Test void pinAndForwardLimits() {
        long a=account();
        var targets=new java.util.ArrayList<String>();
        var ids=new java.util.ArrayList<String>();
        for(int n=0;n<6;n++) {
            long peer=account(),thread=open(a,peer);
            follow(peer,a);
            targets.add(""+thread);
            ids.add(send(a,thread,"target-0"+n,"hello"+n).id());
            if(n<5) chat.pin(a,thread,true);
            else assertThatThrownBy(()->chat.pin(a,thread,true)).isInstanceOf(ApiException.class);
        }
        assertThat(service.recent(a,1,10)).filteredOn(Conversation::pinned).hasSize(5);
        assertThatThrownBy(()->chat.forward(a,"batch-002",new Forward(ids,targets,null))).isInstanceOf(ApiException.class);
        var many=java.util.stream.IntStream.rangeClosed(1,21).mapToObj(String::valueOf).toList();
        assertThatThrownBy(()->chat.forward(a,"batch-003",new Forward(many,targets.subList(0,5),null))).isInstanceOf(ApiException.class);
    }

    @Test @Transactional(propagation=org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void forwardReplayAndConcurrentParticipantChanges() throws Exception {
        String schema=sql.db.queryForObject("SELECT DATABASE()",String.class);
        org.junit.jupiter.api.Assumptions.assumeTrue(schema!=null && schema.matches("qa_q0_[a-f0-9]{32}") && schema.equals(System.getenv("TCM_QA_TEST_SCHEMA")));
        long a=account(),b=account(),c=open(a,b);
        follow(a,b);
        var ids=new java.util.ArrayList<String>();
        for(int n=0;n<20;n++)ids.add(send(b,c,"source-0"+n,"entry "+n).id());
        var targets=new java.util.ArrayList<String>();
        var peers=new java.util.ArrayList<Long>();
        for(int n=0;n<6;n++){
            long peer=account(),thread=open(a,peer);
            peers.add(peer);
            follow(a,peer);
            send(peer,thread,"target-01","start");
            targets.add(""+thread);
        }
        var batch=new Forward(ids,targets.subList(0,1),null);
        assertThat(chat.forward(a,"batch-020",batch)).hasSize(20).allMatch(Outcome::success);
        var forwarded=service.history(peers.get(0),Long.parseLong(targets.get(0)),null,30).items();
        assertThat(forwarded).hasSize(21);
        for(int n=0;n<20;n++){
            assertThat(forwarded.get(n+1).contentText()).isEqualTo("entry "+n);
            assertThat(forwarded.get(n+1).senderId()).isEqualTo(""+a);
        }
        var five=new Forward(ids.subList(0,1),targets.subList(1,6),null);
        var outcomes=chat.forward(a,"batch-005",five);
        assertThat(outcomes).hasSize(5).anyMatch(Outcome::success).anyMatch(r->!r.success());
        assertThat(chat.forward(a,"batch-005",five)).isEqualTo(outcomes);
        assertThatThrownBy(()->chat.forward(a,"batch-005",batch)).isInstanceOf(ApiException.class);
        var pool=Executors.newFixedThreadPool(6);
        var start=new CountDownLatch(1);
        try {
            var tasks=targets.stream().map(thread->pool.submit(()->{
                start.await();
                try {return chat.pin(a,Long.parseLong(thread),true);}
                catch(ApiException e){assertThat(e.status).isEqualTo(409);return false;}
            })).toList();
            start.countDown();
            int pinned=0;
            for(var task:tasks)if(task.get(30,TimeUnit.SECONDS))pinned++;
            assertThat(pinned).isEqualTo(5);
            var clear=pool.submit(()->chat.clear(a,c,"20",false));
            var send=pool.submit(()->send(b,c,"last-001","after"));
            clear.get(30,TimeUnit.SECONDS);
            var last=send.get(30,TimeUnit.SECONDS);
            assertThat(service.history(a,c,null,30).items()).containsExactly(last);
        } finally {pool.shutdownNow();}
    }

    private long account() {
        return sql.insert("INSERT INTO sys_users(username,password_hash,nickname) VALUES(?,'unused','M2')","dm_"+UUID.randomUUID());
    }

    private void follow(long a,long b) {
        sql.db.update("INSERT INTO user_follows(follower_id,followed_id) VALUES(?,?)",a,b);
    }

    private long open(long a,long b) { return Long.parseLong(service.open(a,b,UUID.randomUUID().toString()).id()); }

    private Message send(long a,long c,String key,String content) {
        return service.send(a,c,key,new Send(key,"TEXT",content));
    }

    private long pending(long recipient) {
        return Long.parseLong(service.requests(recipient,"PENDING",1,20).items().get(0).id());
    }

    @Test void independentHttpAndClientKeysRejectMismatchedReplay() {
        long a=account(),b=account(),other=account();
        String key="K".repeat(128);
        long c=Long.parseLong(service.open(a,b,key).id());
        assertThat(service.open(a,b,key).id()).isEqualTo(""+c);
        assertThatThrownBy(()->service.open(a,other,key))
                .isInstanceOfSatisfying(ApiException.class,e->assertThat(e.status).isEqualTo(409));
        var command=new Send("client-123","TEXT","hello");
        var first=service.send(a,c,key,command);
        assertThat(service.send(a,c,key,command)).isEqualTo(first);
        assertThat(service.send(a,c,"another-key",command)).isEqualTo(first);
        assertThatThrownBy(()->service.send(a,c,key,new Send("client-456","TEXT","different")))
                .isInstanceOfSatisfying(ApiException.class,e->assertThat(e.status).isEqualTo(409));
        assertThat(sql.count("SELECT COUNT(*) FROM dm_messages WHERE sender_id=?",a)).isOne();
    }

    @Test void requestIsPrivateIdempotentAndAcceptedOnce() {
        long a=account(), b=account(), stranger=account(), c=open(a,b);
        assertThat(open(b,a)).isEqualTo(c);
        assertThat(service.recent(b,1,10)).isEmpty();
        var first=send(a,c,"first-key","好".repeat(200));
        assertThat(send(a,c,"first-key","好".repeat(200))).isEqualTo(first);
        assertThatThrownBy(()->send(a,c,"first-key","changed")).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->send(a,c,"second-key","second")).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->send(b,c,"cross-key","cross")).isInstanceOf(ApiException.class);
        assertThat(service.history(b,c,null,30).items()).isEmpty();
        assertThat(service.recent(b,1,10)).isEmpty();
        assertThatThrownBy(()->service.history(stranger,c,null,30)).isInstanceOf(ApiException.class);
        long r=pending(b);
        var decision=new Decision(0L,new Send("reply-key","TEXT","你好"));
        assertThatThrownBy(()->service.decide(stranger,r,"reply-key",decision,true)).isInstanceOf(ApiException.class);
        var result=service.decide(b,r,"reply-key",decision,true);
        assertThat(service.decide(b,r,"reply-key",decision,true)).isEqualTo(result);
        assertThatThrownBy(()->service.decide(b,r,"reply-key",new Decision(0L,null),false)).isInstanceOf(ApiException.class);
        assertThat(service.history(a,c,null,1).nextBeforeSeq()).isEqualTo("2");
        assertThat(service.history(b,c,2L,30).items()).containsExactly(first);
        assertThat(service.requests(b,"PENDING",1,10).total()).isZero();
        assertThat(service.requests(b,"PROCESSED",1,10).total()).isOne();
        assertThat(send(a,c,"third-key","好".repeat(2000)).seqNo()).isEqualTo("3");
        service.changeScope(b,Scope.MUTUAL,0L);
        assertThatThrownBy(()->send(a,c,"later-key","hi")).isInstanceOf(ApiException.class);
        assertThat(service.history(a,c,null,30).items()).hasSize(3);
    }

    @Test void rejectDoesNotDiscloseStatusAndCooldownAllowsOneMoreRequest() {
        long a=account(), b=account(), c=open(a,b);
        send(a,c,"request1","hello");
        String before=service.history(a,c,null,30).conversation().action();
        long request=pending(b);
        service.decide(b,request,"decision1",new Decision(0L,null),false);
        assertThat(service.history(a,c,null,30).conversation().action()).isEqualTo(before);
        assertThatThrownBy(()->send(a,c,"request2","again")).isInstanceOf(ApiException.class);
        sql.db.update("UPDATE dm_requests SET decided_at=UTC_TIMESTAMP(3)-INTERVAL 31 DAY,cooldown_until=UTC_TIMESTAMP(3)-INTERVAL 1 DAY WHERE id=?",request);
        assertThat(service.history(a,c,null,30).conversation().action()).isEqualTo("REQUEST_AGAIN");
        send(a,c,"request2","again");
        service.decide(b,pending(b),"decision2",new Decision(0L,null),true);
        assertThat(service.history(b,c,null,30).items()).extracting(Message::contentText).containsExactly("again");
    }

    @Test void permissionsRecheckedAndBlockingIsMutual() throws Exception {
        long a=account(), b=account(), c=open(a,b);
        follow(a,b);
        assertThat(service.open(a,b,UUID.randomUUID().toString()).action()).isEqualTo("REQUEST");
        service.changeScope(b,Scope.FOLLOWING,0L);
        assertThatThrownBy(()->service.changeScope(b,Scope.EVERYONE,0L)).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->send(a,c,"request1","hi")).isInstanceOf(ApiException.class);
        follow(b,a);
        service.changeScope(b,Scope.MUTUAL,1L);
        send(a,c,"request1","hi");
        service.changeScope(b,Scope.NOBODY,2L);
        assertThatThrownBy(()->send(a,c,"request2","hi")).isInstanceOf(ApiException.class);
        service.changeScope(b,Scope.EVERYONE,3L);
        service.block(a,b,true);
        service.block(a,b,true);
        assertThat(service.blocks(a)).hasSize(1);
        assertThat(sql.count("SELECT COUNT(*) FROM user_follows WHERE follower_id IN (?,?)",a,b)).isZero();
        assertThatThrownBy(()->send(a,c,"request2","hi")).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->send(b,c,"request3","hi")).isInstanceOf(ApiException.class);
        mvc.perform(put("/api/v1/users/"+a+"/follow").with(user(""+b))).andExpect(status().isForbidden());
        assertThat(service.history(b,c,null,30).items()).hasSize(1);
        service.block(b,a,true);
        service.block(a,b,false);
        assertThat(service.open(a,b,UUID.randomUUID().toString()).action()).isEqualTo("UNAVAILABLE");
        service.block(b,a,false);
        assertThat(sql.count("SELECT COUNT(*) FROM user_follows WHERE follower_id IN (?,?)",a,b)).isZero();
    }

    @Test void invalidRequestsAndDailyLimit() {
        long a=account(), b=account(), c=open(a,b);
        for(String text:new String[]{"好".repeat(201),"https://example.org","www.test.cn","微信 abc","a@b.test","１３８ ００００ ００００"}) {
            assertThatThrownBy(()->send(a,c,"request1",text)).isInstanceOf(ApiException.class);
        }
        assertThatThrownBy(()->DirectText.normalize("好".repeat(2001))).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->service.send(a,c,"image-key",new Send("image-key","IMAGE","picture"))).isInstanceOf(ApiException.class);
        for(int i=0;i<10;i++) send(a,open(a,account()),"request-"+i,"你好"+i);
        assertThatThrownBy(()->send(a,c,"request1","hi")).isInstanceOfSatisfying(ApiException.class,e->assertThat(e.status).isEqualTo(429));
    }

    @Test void minuteAndDuplicateLimitsAndReadPrivacy() throws Exception {
        long a=account(), b=account(), c=open(a,b);
        follow(b,a);
        for(int i=0;i<3;i++) send(a,c,"same-key"+i,"重复");
        assertThatThrownBy(()->send(a,c,"same-key3","重复")).isInstanceOfSatisfying(ApiException.class,e->assertThat(e.status).isEqualTo(429));
        for(int i=0;i<27;i++) send(a,c,"text-key"+i,"正常消息"+i);
        String url="/api/v1/me/conversations/"+c+"/messages";
        mvc.perform(post(url).with(user(""+a)).contentType("application/json").header("Idempotency-Key","last-key")
                .content(json.writeValueAsBytes(Map.of("messageType","TEXT","clientMessageId","last-key","contentText","limit"))))
                .andExpect(status().isTooManyRequests()).andExpect(header().exists("Retry-After"));
        mvc.perform(get(url)).andExpect(status().isUnauthorized());
        mvc.perform(get(url).with(user(""+account()))).andExpect(status().isNotFound());
        mvc.perform(get(url).with(user(""+a))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(30))
                .andExpect(jsonPath("$.data.items[0].readAt").doesNotExist())
                .andExpect(jsonPath("$.data.conversation.peer.online").doesNotExist());
    }

    @Test @Transactional(propagation=org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void concurrentFirstSendsProduceOneRequestAndReplyFailureRollsBack() throws Exception {
        String schema=sql.db.queryForObject("SELECT DATABASE()",String.class);
        org.junit.jupiter.api.Assumptions.assumeTrue(schema!=null && schema.matches("qa_q0_[a-f0-9]{32}") && schema.equals(System.getenv("TCM_QA_TEST_SCHEMA")));
        long a=account(), b=account(), c=open(a,b);
        var start=new CountDownLatch(1);
        var pool=Executors.newFixedThreadPool(2);
        try {
            var tasks=java.util.List.of(a,b).stream().map(actor->pool.submit(()->{
                start.await();
                try { send(actor,c,"cross-key"+actor,"hello");return actor; }
                catch(ApiException e) { assertThat(e.status).isEqualTo(409);return 0L; }
            })).toList();
            start.countDown();
            long winner=0;
            for(var f:tasks) winner+=f.get(15,TimeUnit.SECONDS);
            assertThat(winner).isIn(a,b);
            long receiver=winner==a?b:a;
            long request=pending(receiver);
            service.changeScope(winner,Scope.NOBODY,0L);
            long previous=sync.head(receiver);
            assertThatThrownBy(()->service.decide(receiver,request,"reply-key",
                    new Decision(0L,new Send("reply-key","TEXT","hi")),true)).isInstanceOf(ApiException.class);
            assertThat(pending(receiver)).isEqualTo(request);
            assertThat(sync.head(receiver)).isEqualTo(previous);
            assertThat(sql.count("SELECT COUNT(*) FROM message_outbox_events WHERE recipient_id=?",receiver)).isEqualTo(previous);
            assertThat(service.history(receiver,c,null,30).items()).isEmpty();
        } finally { pool.shutdownNow(); }
    }
}
