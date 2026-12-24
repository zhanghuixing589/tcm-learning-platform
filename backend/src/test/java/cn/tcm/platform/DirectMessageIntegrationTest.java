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

    @Autowired cn.tcm.platform.messaging.application.HistoryRetention retention;
    @Autowired cn.tcm.platform.messaging.application.MessagePreferences preferences;
    @Autowired cn.tcm.platform.messaging.application.MessageAlerts alerts;

    @Test void timedQuietSettingsPreserveDeadlineAndInteractionVersion() throws Exception {
        long actor=account();
        String path="/api/v1/me/message-settings";
        var fields=(com.fasterxml.jackson.databind.node.ObjectNode)json.valueToTree(preferences.get(actor).get("options"));
        fields.put("quietMode","H8");
        var expected=java.time.Instant.now().plus(java.time.Duration.ofHours(8));
        String deadline=null;
        for(int version=0;version<2;version++){
            fields.put("dmSound",version==1);
            mvc.perform(put(path).with(user(""+actor)).contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("dmScope","MUTUAL","lockVersion",version,"options",fields))))
                .andExpect(status().isOk());
            String end=(String)preferences.get(actor).get("quietUntil");
            if(deadline==null){
                deadline=end;
                assertThat(java.time.Duration.between(expected,java.time.Instant.parse(end)).abs().toSeconds()).isLessThan(60);
            }
            assertThat(end).isNotNull().isEqualTo(deadline);
        }
        for(int attempt=0;attempt<2;attempt++){
            mvc.perform(put("/api/v1/me/notifications/preferences").with(user(""+actor)).contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("mentionScope","NOBODY","lockVersion",2,"disabled",java.util.List.of("LIKES")))))
                .andExpect(attempt==1?status().isConflict():status().isOk());
        }
        assertThat(sync.head(actor)).isEqualTo(3);
        sql.db.update("UPDATE user_message_settings SET quiet_until=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND WHERE user_id=?",actor);
        mvc.perform(get(path).with(user(""+actor))).andExpect(jsonPath("$.data.options.quietMode").value("OFF"));
    }

    @Test void preferenceVersionMutePreviewAndReset() throws Exception {
        long a=account(),b=account(),c=open(a,b);
        send(a,c,"privacy-01","private");
        long event=sql.count("SELECT MAX(id) FROM message_sync_events WHERE user_id=?",b);
        assertThat(alerts.hint(b,event)).doesNotContainValue("private").containsKey("title");
        assertThatThrownBy(()->alerts.hint(a,event)).isInstanceOf(ApiException.class);
        String path="/api/v1/me/message-settings";
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        var options=json.valueToTree(preferences.get(b).get("options"));
        var fields=(com.fasterxml.jackson.databind.node.ObjectNode)options;
        fields.put("quietMode","DAILY").put("quietEnd","22:00");
        var body=Map.of("dmScope","EVERYONE","lockVersion",0,"options",fields);
        mvc.perform(put(path).with(user(""+b)).contentType("application/json").content(json.writeValueAsBytes(body)))
            .andExpect(status().isBadRequest());
        fields.put("quietEnd","08:00").put("previewEnabled",true);
        mvc.perform(put(path).with(user(""+b)).contentType("application/json").content(json.writeValueAsBytes(body)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.lockVersion").value(1));
        assertThat(alerts.hint(b,event)).containsEntry("body","private");
        mvc.perform(put(path).with(user(""+b)).contentType("application/json").content(json.writeValueAsBytes(body)))
            .andExpect(status().isConflict());
        String mute="/api/v1/me/conversations/"+c+"/mute";
        var muted=json.writeValueAsBytes(Map.of("muted",true));
        mvc.perform(put(mute).with(user(""+account())).contentType("application/json").content(muted))
            .andExpect(status().isNotFound());
        service.decide(b,pending(b),"privacy-ok",new Decision(0L,null),true);
        long before=sync.head(b);
        for(int i=0;i<2;i++)mvc.perform(put(mute).with(user(""+b)).contentType("application/json").content(muted))
            .andExpect(status().isOk());
        assertThat(sync.head(b)).isEqualTo(before+1);
        assertThat(unread.summary(b)).containsEntry("dmCount",0L);
        mvc.perform(put(path).with(user(""+b)).contentType("application/json")
            .content(json.writeValueAsBytes(Map.of("reset",true,"lockVersion",1))))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.options.previewEnabled").value(false))
            .andExpect(jsonPath("$.data.mutedThreads[0]").value(""+c));
        sql.db.update("INSERT INTO user_notifications(user_id,event_key,kind,title,body) VALUES(?,?,'ANNOUNCEMENT','t','b')",b,UUID.randomUUID().toString());
        long notice=sql.count("SELECT MAX(id) FROM message_sync_events WHERE user_id=?",b);
        assertThat(alerts.hint(b,notice)).containsKey("title");
        sql.db.update("UPDATE user_message_settings SET announcements_enabled=0 WHERE user_id=?",b);
        assertThat(alerts.hint(b,notice)).isEmpty();
        assertThat(unread.summary(b)).containsEntry("notificationCount",1L);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"D30","D90","D180","Y1"})
    void retentionOnlyAdvancesOwnExpiredPrefix(String mode){
        long a=account(),b=account(),c=open(a,b);
        send(a,c,"history-01","past");
        service.decide(b,pending(b),"history-ok",new Decision(0L,null),true);
        send(a,c,"history-02","keep");
        var now=java.time.LocalDateTime.now(java.time.ZoneOffset.UTC).withNano(0);
        var cutoff=mode.equals("Y1")?now.minusYears(1):now.minusDays(Integer.parseInt(mode.substring(1)));
        sql.db.update("UPDATE dm_messages SET created_at=IF(seq_no=1,?,?) WHERE conversation_id=?",cutoff.minusSeconds(1),cutoff,c);
        assertThat(retention.clean(b,now)).isZero();
        sql.db.update("UPDATE user_message_settings SET retention_mode=? WHERE user_id=?",mode,b);
        assertThat(retention.clean(b,now)).isOne();
        assertThat(retention.clean(b,now)).isZero();
        assertThat(unread.summary(b)).containsEntry("dmCount",1L);
        assertThat(sql.count("SELECT cleared_before_seq FROM dm_participants WHERE user_id=?",a)).isZero();
        assertThat(sql.count("SELECT COUNT(*) FROM dm_messages WHERE conversation_id=?",c)).isEqualTo(2);
    }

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
                .andExpect(status().isBadRequest());
        assertThat(unread.summary(b)).containsEntry("dmCount",2L);
        sql.db.update("UPDATE dm_participants SET manual_unread=1 WHERE user_id=?",b);
        var snapshot=json.valueToTree(unread.summary(b));
        assertThat(snapshot.path("manualUnread").isEmpty()).isTrue();
        String last=snapshot.path("conversations").path(""+c).path("lastSeq").asText();
        assertThat(last).isEqualTo("2");
        send(a,c,"another-3","four");
        for(int i=0;i<2;i++) mvc.perform(put(url).with(user(""+b)).contentType("application/json")
                .content(json.writeValueAsBytes(Map.of("readThroughSeq",last))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.readThroughSeq").value("3"))
                .andExpect(jsonPath("$.data.manualUnread").value(false));
        assertThat(unread.summary(b)).containsEntry("dmCount",1L);
        assertThat(sql.count("SELECT COUNT(*) FROM dm_participants WHERE user_id=? AND manual_unread=1",b)).isZero();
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

    @Test @Transactional(propagation=org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void dispatchersCanClaimWhileSharesAreSent() throws Exception {
        String schema=sql.db.queryForObject("SELECT DATABASE()",String.class);
        org.junit.jupiter.api.Assumptions.assumeTrue(schema!=null && schema.matches("qa_q0_[a-f0-9]{32}")
                && schema.equals(System.getenv("TCM_QA_TEST_SCHEMA")));
        long a=account(),b=account(),c=open(a,b);
        follow(b,a);
        send(a,c,"dispatch-start","hello");
        var claimed=ConcurrentHashMap.<Long>newKeySet();
        var workers=Executors.newFixedThreadPool(3);
        var start=new CountDownLatch(1);
        try {
            Callable<Void> consumer=()->{
                start.await();
                for(int n=0;n<40;n++){
                    var lease=outbox.claim(b);
                    if(lease==null) continue;
                    assertThat(claimed.add(lease.id())).isTrue();
                    assertThat(outbox.finish(lease,true)).isTrue();
                }
                return null;
            };
            var one=workers.submit(consumer);
            var two=workers.submit(consumer);
            var sender=workers.submit(()->{
                start.await();
                for(int n=0;n<12;n++)share(a,c,"USER",account());
                return null;
            });
            start.countDown();
            sender.get(60,TimeUnit.SECONDS);
            one.get(60,TimeUnit.SECONDS);
            two.get(60,TimeUnit.SECONDS);
            assertThat(sql.count("SELECT COUNT(*) FROM message_outbox_events WHERE recipient_id=?",b)).isEqualTo(13);
            assertThat(chat.search(b,c,"",null,null,"USER",null)).hasSize(12);
        } finally { workers.shutdownNow(); }
    }

    private Message share(long actor,long thread,String type,long target) {
        String key=UUID.randomUUID().toString();
        return service.send(actor,thread,key,new Send(key,"SHARE",null,null,null,new Share(type,""+target,null,null)));
    }

    @Test void publicCardsFollowPublicationPointersAndEvidence() {
        long a=account(),b=account(),c=open(a,b);
        follow(b,a);
        send(a,c,"start-001","hello");
        var db=sql.db;
        long doc=sql.insert("""
            INSERT INTO source_documents(title,source_type,source_url,submitted_by,review_state)
            VALUES('test','BOOK','https://example.org/test',?,'APPROVED')
            """,a);
        var knowledge=new java.util.ArrayList<Long>();
        for(String type:java.util.List.of("CONCEPT","HERB","FORMULA","POST")){
            boolean post=type.equals("POST");
            long resource=sql.insert("INSERT INTO content_resources(resource_type,owner_id) VALUES(?,?)",post?"POST":"KNOWLEDGE",a);
            if(post) db.update("INSERT INTO community_post_profiles(resource_id,section_id) SELECT ?,id FROM community_sections WHERE code='purpose-discussion'",resource);
            else db.update("INSERT INTO knowledge_entries(resource_id,knowledge_type) VALUES(?,?)",resource,type);
            Message first=null;
            for(int i=1;i<=2;i++){
                String title=type+i;
                long rev=sql.insert("""
                    INSERT INTO content_revisions(resource_id,version_no,title,body,created_by,revision_state)
                    VALUES(?,?,?,'body',?,'APPROVED')
                    """,resource,i,title,a);
                if(!post){
                    db.update("INSERT INTO knowledge_revision_names(revision_id,knowledge_type,canonical_name) VALUES(?,?,?)",rev,type,title);
                    db.update("INSERT INTO revision_evidence(revision_id,document_id,location_label,quote_text) VALUES(?,?,'test','sample')",rev,doc);
                }
                db.update("UPDATE content_resources SET published_revision_id=?,visibility_status='PUBLISHED' WHERE id=?",rev,resource);
                if(i==1)first=share(a,c,type,resource);
                var card=service.card(b,c,Long.parseLong(first.id()));
                assertThat(card.title()).isEqualTo(title);
                assertThat(card.updated()).isEqualTo(i==2);
                assertThat(service.shares(a,"MINE",type,title,1)).hasSize(1);
                assertThat(service.shares(b,"MINE",type,title,1)).isEmpty();
            }
            long mid=Long.parseLong(first.id());
            Message original=first;
            assertThatThrownBy(()->service.send(a,c,"stale-"+type,new Send("stale-"+type,"SHARE",null,null,null,
                    new Share(type,""+resource,original.share().targetVersionId(),null)))).isInstanceOf(ApiException.class);
            if(post){
                db.update("UPDATE content_resources SET visibility_status='DRAFT',published_revision_id=NULL WHERE id=?",resource);
                assertThat(service.card(b,c,mid).targetId()).isNull();
            }else knowledge.add(mid);
        }
        db.update("UPDATE source_documents SET availability='SUSPENDED' WHERE id=?",doc);
        for(long mid:knowledge)assertThat(service.card(b,c,mid).title()).isNull();
        long circle=sql.insert("""
            INSERT INTO community_circles(name,normalized_name,description,rules_text,theme,creator_id,owner_id,policy_id,observation_started_at)
            VALUES('Share circle','share circle','','','Study',?,?,1,UTC_TIMESTAMP(3))
            """,a,a);
        assertThat(share(a,c,"CIRCLE",circle).share().title()).isEqualTo("Share circle");
        long run=sql.insert("INSERT INTO document_parse_runs(document_id,parse_version,parser_name,status) VALUES(?,1,'fixture','SUCCEEDED')",doc);
        long edition=sql.insert("""
            INSERT INTO source_reading_editions(document_id,parse_run_id,processing_run_id,reading_version_no,schema_version,
             parser_name,format,file_sha256,capabilities,reading_modes,stage_results,metadata,outline,warnings)
            VALUES(?,?,?,1,2,'deterministic-v2','TXT',REPEAT('a',64),'{}','[]','{}','{}','[]','[]')
            """,doc,run,run);
        long file=sql.insert("INSERT INTO file_objects(sha256,storage_key,original_name,mime_type,byte_size,uploaded_by) VALUES(REPEAT('a',64),'share','test.txt','text/plain',10,?)",a);
        long product=sql.insert("""
            INSERT INTO file_processing_products(file_id,file_sha256,processor_version,status,reading_edition_id)
            VALUES(?,REPEAT('a',64),?,'SUCCEEDED',?)
            """,file,cn.tcm.platform.source.infrastructure.ReadingProductAccess.VERSION,edition);
        long science=sql.insert("INSERT INTO science_resources(submitted_by) VALUES(?)",a);
        long rev=sql.insert("""
            INSERT INTO science_revisions(resource_id,version_no,file_id,title,rights,submitted_by,review_state,professional_state,risk_level)
            VALUES(?,1,?,'Science',JSON_OBJECT('publicReadingAllowed',CAST('true' AS JSON)),?,'APPROVED','APPROVED','LOW')
            """,science,file,a);
        db.update("INSERT INTO science_revision_processing(revision_id,file_id,product_id) VALUES(?,?,?)",rev,file,product);
        db.update("UPDATE science_resources SET current_revision_id=?,published_revision_id=?,publication_state='PUBLISHED' WHERE id=?",rev,rev,science);
        long mid=Long.parseLong(share(a,c,"SCIENCE",science).id());
        assertThat(service.card(b,c,mid).title()).isEqualTo("Science");
        db.update("UPDATE science_resources SET rights_revoked_revision_id=? WHERE id=?",rev,science);
        assertThat(service.card(b,c,mid).title()).isNull();
    }

    @Test void shareAccessAndRevocation() {
        long a=account(),b=account(),x=account(),c=open(a,b),d=open(a,x);
        String key="share-001";
        var command=new Send(key,"SHARE",null,null,null,new Share("USER",""+x,null,"你好"));
        assertThatThrownBy(()->service.send(a,c,key,command)).isInstanceOf(ApiException.class);
        follow(b,a);
        follow(x,a);
        send(a,c,"start-001","hello");
        send(a,d,"start-002","world");
        assertThat(service.recipients(a,"M2",1).items()).hasSize(2);
        for(String source:java.util.List.of("ALL","MINE","HISTORY","BOOKMARK"))
            service.shares(a,source,"","",1);
        var message=service.send(a,c,key,command);
        long mid=Long.parseLong(message.id());
        assertThat(service.send(a,c,key,command).id()).isEqualTo(message.id());
        assertThat(service.card(b,c,mid).title()).isEqualTo("M2");
        assertThatThrownBy(()->service.card(x,c,mid)).isInstanceOf(ApiException.class);
        assertThat(chat.search(b,c,"M2",null,null,"USER",null)).hasSize(1);
        var batch=new Forward(java.util.List.of(message.id()),java.util.List.of(""+d),null);
        assertThat(chat.forward(a,"send-card-1",batch)).allMatch(Outcome::success);
        sql.db.update("UPDATE sys_users SET status='DISABLED' WHERE id=?",x);
        var gone=service.card(b,c,mid);
        assertThat(gone.title()).isNull();
        assertThat(gone.targetId()).isNull();
        assertThat(gone.note()).isEqualTo("你好");
        assertThat(chat.search(b,c,"M2",null,null,"",null)).isEmpty();
        assertThat(chat.search(b,c,"你好",null,null,"SHARE",null)).hasSize(1);
        assertThat(chat.forward(a,"send-card-2",batch)).noneMatch(Outcome::success);
        assertThat(chat.recall(a,mid,0L).share()).isNull();
        assertThatThrownBy(()->service.card(b,c,mid)).isInstanceOf(ApiException.class);
    }

    @Test void stickerPackPublicationAndUpload() throws Exception {
        long admin=officer(),member=account();
        String base="/api/v1/admin/sticker-packs";
        var pack=Map.of("name","学习","sortOrder",1,"status","OFF");
        var result=mvc.perform(post(base).with(user(""+admin)).contentType("application/json")
            .content(json.writeValueAsBytes(pack))).andExpect(status().isOk()).andReturn();
        String packId=json.readTree(result.getResponse().getContentAsByteArray()).path("data").asText();
        String upload=base+"/"+packId+"/stickers";
        var bytes=new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(8,8,1),"gif",bytes);
        var file=new org.springframework.mock.web.MockMultipartFile("file","s.gif","image/gif",bytes.toByteArray());
        mvc.perform(multipart(upload).file(file).param("name","学习").param("sortOrder","1")
            .with(user(""+member))).andExpect(status().isForbidden());
        mvc.perform(multipart(upload).file(png(new byte[8])).param("name","学习").param("sortOrder","1")
            .with(user(""+admin))).andExpect(status().isBadRequest());
        var created=mvc.perform(multipart(upload).file(file).param("name","学习").param("sortOrder","1")
            .with(user(""+admin))).andExpect(status().isOk()).andReturn();
        String key=json.readTree(created.getResponse().getContentAsByteArray()).path("data").asText();
        mvc.perform(multipart(upload).file(file).param("name","重复").param("sortOrder","1")
            .with(user(""+admin))).andExpect(status().isConflict());
        var update=json.writeValueAsBytes(Map.of("name","学习","sortOrder",1,"status","ON","version",0));
        mvc.perform(put("/api/v1/admin/stickers/"+key).with(user(""+admin)).contentType("application/json")
            .content(update)).andExpect(status().isOk());
        String fav="/api/v1/me/stickers/"+key+"/favorite?enabled=true";
        mvc.perform(put(fav).with(user(""+member))).andExpect(status().isConflict());
        mvc.perform(put(base+"/"+packId).with(user(""+admin)).contentType("application/json")
            .content(update)).andExpect(status().isOk());
        mvc.perform(put(fav).with(user(""+member))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/me/stickers").with(user(""+member)))
            .andExpect(jsonPath("$.data.items[0].id").value(key));
    }

    @Test void stickerLifecycleAndEvidence() throws Exception {
        long a=account(),b=account(),c=open(a,b),admin=officer();
        String me="/api/v1/me/stickers",manage="/api/v1/admin/stickers";
        String postPath="/api/v1/me/conversations/"+c+"/messages";
        String input="""
            {"clientMessageId":"sticker-01","messageType":"STICKER","stickerId":"2"}
            """;
        mvc.perform(get(manage).with(user(""+a))).andExpect(status().isForbidden());
        mvc.perform(get(me).with(user(""+a))).andExpect(jsonPath("$.data.items[1].id").value("2"));
        mvc.perform(post(postPath).with(user(""+a)).header("Idempotency-Key","sticker-01")
            .contentType("application/json").content(input)).andExpect(status().isBadRequest());
        send(a,c,"sticker-first","你好🌿");
        service.decide(b,pending(b),"sticker-ok",new Decision(0L,null),true);
        long files=sql.count("SELECT COUNT(*) FROM dm_attachments");
        for(int n=0;n<2;n++) {
            mvc.perform(put(me+"/2/favorite?enabled=true").with(user(""+a))).andExpect(status().isOk());
            mvc.perform(post(postPath).with(user(""+a)).header("Idempotency-Key","sticker-01")
                .contentType("application/json").content(input)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.stickerId").value("2"));
        }
        assertThat(sql.count("SELECT COUNT(*) FROM dm_attachments")).isEqualTo(files);
        mvc.perform(get(me).with(user(""+b))).andExpect(jsonPath("$.data.items[1].favorite").value(0));
        mvc.perform(get(me).with(user(""+a))).andExpect(jsonPath("$.data.items[1].favorite").value(1));
        mvc.perform(put(me+"/2/favorite?enabled=false").with(user(""+a))).andExpect(status().isOk());
        assertThat(sql.count("SELECT COUNT(*) FROM dm_sticker_favorites WHERE user_id=?",a)).isZero();
        var history=service.history(b,c,null,20).items();
        assertThat(history).hasSize(2);
        var msg=history.stream().filter(x->"STICKER".equals(x.messageType())).findFirst().orElseThrow();
        String path=me+"/2/image?messageId="+msg.id();
        var off=Map.of("name","眨眼","sortOrder",9,"status","OFF","version",0);
        for(int n=0;n<2;n++) mvc.perform(put(manage+"/2").with(user(""+admin)).contentType("application/json")
            .content(json.writeValueAsBytes(off))).andExpect(n==0?status().isOk():status().isConflict());
        mvc.perform(get(me+"/2/image").with(user(""+a))).andExpect(status().isNotFound());
        mvc.perform(get(path).with(user(""+account()))).andExpect(status().isNotFound());
        mvc.perform(get(path).with(user(""+b))).andExpect(status().isOk()).andExpect(content().contentType("image/gif"));
        mvc.perform(post(postPath).with(user(""+a)).header("Idempotency-Key","sticker-02")
            .contentType("application/json").content(input.replace("01","02"))).andExpect(status().isConflict());
        mvc.perform(put(manage+"/2").with(user(""+admin)).contentType("application/json")
            .content(json.writeValueAsBytes(Map.of("name","眨眼","sortOrder",9,"status","BLOCKED","version",1))))
            .andExpect(status().isOk());
        mvc.perform(get(path).with(user(""+b))).andExpect(status().isNotFound());
        command(b,REPORT,Map.of("conversationId",""+c,"messageIds",java.util.List.of(msg.id()),"reasonCode","SPAM"),200);
        assertThat(sql.count("SELECT COUNT(*) FROM dm_evidence_snapshots WHERE source_message_id=? AND media_type='image/gif' AND image_bytes IS NOT NULL",msg.id())).isOne();
    }

    private long officer(){
        long u=account();
        sql.db.update("INSERT INTO sys_user_roles(user_id,role_id) VALUES(?,4)",u);
        return u;
    }
    private static final String REPORT="/api/v1/me/message-reports", CASE="/api/v1/messaging/governance/cases/",
            PENALTY="/api/v1/me/message-penalties/";
    private String command(long userId,String path,Map<String,Object> fields,int code) throws Exception{
        var result=mvc.perform(post(path).with(user(""+userId)).contentType("application/json")
                .header("Idempotency-Key",UUID.randomUUID().toString()).content(json.writeValueAsBytes(fields)))
                .andExpect(status().is(code)).andReturn();
        return json.readTree(result.getResponse().getContentAsByteArray()).path("data").path("id").asText();
    }
    private void step(long u,String key,int version,String action,int severity,int status) throws Exception{
        command(u,CASE+key+"/"+action,Map.of("lockVersion",version,"risk","HIGH","reason","test",
            "summary","result","basis","rule","policy","v1","outcome","VIOLATION","severity",severity,"days",1),status);
    }
    @Autowired cn.tcm.platform.messaging.application.CaseMaintenance maintenance;

    @Test void snapshotsRequireAssignmentAndSurviveRecall() throws Exception{
        long a=officer(),b=officer(),c=open(a,b),handler=officer(),other=officer();
        follow(b,a);
        var msg=send(a,c,"case-key1","fixture");
        var bytes=new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(4,4,1),"png",bytes);
        String file=images.upload(a,png(bytes.toByteArray())).get("attachmentId").toString();
        var picture=service.send(a,c,"case-img1",new Send("case-img1","IMAGE",null,file,null));
        var body=Map.<String,Object>of("conversationId",""+c,"messageIds",java.util.List.of(msg.id(),picture.id()),"reasonCode","ABUSE");
        String k=command(b,REPORT,body,200);
        chat.recall(a,Long.parseLong(msg.id()),0L);
        chat.recall(a,Long.parseLong(picture.id()),0L);
        String path=CASE+k+"/evidence/"+sql.count("SELECT MIN(id) FROM dm_evidence_snapshots WHERE case_id=?",k);
        mvc.perform(get(path).with(user(""+handler))).andExpect(status().isForbidden());
        step(b,k,1,"claim",0,403);
        step(a,k,1,"claim",0,403);
        step(handler,k,1,"claim",0,200);
        mvc.perform(get(path).with(user(""+handler))).andExpect(status().isOk()).andExpect(jsonPath("$.data.payload").value("fixture"));
        assertThat(sql.count("SELECT COUNT(*) FROM dm_evidence_snapshots WHERE case_id=? AND image_bytes=?",k,bytes.toByteArray())).isEqualTo(1);
        step(handler,k,2,"recuse",0,200);
        step(other,k,3,"claim",0,200);
        mvc.perform(get(path).with(user(""+handler))).andExpect(status().isForbidden());
        assertThat(sql.count("SELECT COUNT(*) FROM dm_evidence_access WHERE case_id=?",k)).isEqualTo(3);
        mvc.perform(get(REPORT+"/"+k).with(user(""+other))).andExpect(status().isNotFound());
        command(b,REPORT,body,404);
    }

    @Test void majorPenaltyIndependentReviewAndTwoRounds() throws Exception{
        long a=account(),b=account(),c=open(a,b),handler=officer(),reviewer=officer(),third=officer(),fourth=officer();
        follow(b,a);
        var msg=send(a,c,"case-key2","fixture");
        String k=command(b,REPORT,Map.of("conversationId",""+c,"messageIds",java.util.List.of(msg.id()),"reasonCode","SPAM"),200);
        step(handler,k,1,"claim",0,200);
        step(handler,k,2,"accept",0,200);
        step(handler,k,3,"limit",0,200);
        send(a,c,"case-key3","existing");
        long x=account(),newThread=open(a,x);
        assertThatThrownBy(()->send(a,newThread,"case-key4","hello")).isInstanceOf(ApiException.class);
        step(handler,k,4,"decide",6,200);
        step(handler,k,5,"claim",0,403);
        step(reviewer,k,5,"claim",0,200);
        step(reviewer,k,6,"approve",0,200);
        assertThatThrownBy(()->send(a,c,"case-key5","blocked")).isInstanceOf(ApiException.class);
        send(b,c,"case-key6","received");
        String find="SELECT current_decision_id FROM dm_governance_cases WHERE id=?";
        command(a,PENALTY+k+"/appeals",Map.of("decisionId",""+sql.count(find,k),"statement","test","lockVersion",7),200);
        step(reviewer,k,8,"claim",0,403);
        step(third,k,8,"claim",0,200);
        step(third,k,9,"adjust",3,200);
        sql.db.update("UPDATE dm_decisions SET deadline=UTC_TIMESTAMP(3) WHERE id=?",sql.count(find,k));
        command(a,PENALTY+k+"/late-intakes",Map.of("decisionId",""+sql.count(find,k),"statement","test","lockVersion",10),200);
        assertThat(sql.count("SELECT appeal_rounds FROM dm_governance_cases WHERE id=?",k)).isOne();
        step(fourth,k,11,"claim",0,200);
        step(fourth,k,12,"admit",0,200);
        step(fourth,k,13,"revoke",0,200);
        send(a,c,"case-key7","restored");
        command(a,PENALTY+k+"/appeals",Map.of("decisionId",""+sql.count(find,k),"statement","test","lockVersion",14),409);
        sql.db.update("UPDATE dm_governance_cases SET closed_at=UTC_TIMESTAMP()-INTERVAL 181 DAY WHERE id=?",k);
        maintenance.run();
        assertThat(sql.count("SELECT COUNT(*) FROM dm_evidence_snapshots WHERE case_id=?",k)).isZero();
    }

    @Test void evidenceScopeReceiptsDeadlinesAndOverlappingRestrictions() throws Exception{
        long a=account(),b=account(),c=open(a,b),x=account(),other=open(a,x),handler=officer();
        follow(b,a);follow(x,a);
        var first=send(a,c,"m9-scope1","first");
        var foreign=send(a,other,"m9-scope2","elsewhere");
        var self=send(b,c,"m9-scope3","self");
        for(var ids:java.util.List.of(java.util.List.of(self.id()),java.util.List.of(foreign.id()),
                java.util.stream.LongStream.range(1,22).mapToObj(Long::toString).toList())){
            command(b,REPORT,Map.of("conversationId",""+c,"messageIds",ids,"reasonCode","SPAM"),ids.contains(foreign.id()) && ids.size()==1?404:400);
        }
        command(b,REPORT,Map.of("conversationId",""+c,"messageIds",java.util.List.of(first.id()),"reasonCode","SPAM","contentText","forged"),400);
        var input=Map.of("conversationId",""+c,"messageIds",java.util.List.of(first.id(),self.id()),"reasonCode","SPAM");
        String k=null;
        for(int i=0;i<2;i++){
            var response=mvc.perform(post(REPORT).with(user(""+b)).contentType("application/json")
                    .header("Idempotency-Key","m9-retry").content(json.writeValueAsBytes(input)))
                    .andExpect(status().isOk()).andReturn();
            var receipt=json.readTree(response.getResponse().getContentAsByteArray()).path("data").path("id").asText();
            if(k!=null)assertThat(receipt).isEqualTo(k);
            k=receipt;
        }
        step(handler,k,1,"claim",0,200);
        step(handler,k,1,"accept",0,409);
        step(handler,k,2,"accept",0,200);
        step(handler,k,3,"request-evidence",0,200);
        sql.db.update("UPDATE dm_governance_cases SET due_at=UTC_TIMESTAMP()-INTERVAL 1 DAY WHERE id=?",k);
        maintenance.run();maintenance.run();
        step(handler,k,5,"decide",3,200);
        String second=command(x,REPORT,Map.of("conversationId",""+other,"messageIds",java.util.List.of(foreign.id()),"reasonCode","SPAM"),200);
        step(handler,second,1,"claim",0,200);
        step(handler,second,2,"accept",0,200);
        step(handler,second,3,"decide",2,200);
        sql.db.update("UPDATE dm_penalties SET ends_at=UTC_TIMESTAMP()-INTERVAL 1 SECOND WHERE case_id=?",k);
        send(a,c,"m9-scope4","active");
        long stranger=open(a,account());
        assertThatThrownBy(()->send(a,stranger,"m9-scope5","limited")).isInstanceOf(ApiException.class);
        maintenance.run();
        assertThat(sql.count("SELECT COUNT(*) FROM dm_penalties WHERE case_id=? AND status='EXPIRED'",k)).isOne();
        mvc.perform(get(PENALTY+k).with(user(""+a))).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.decisions[0].severity").value(3)).andExpect(jsonPath("$.data.reporter").doesNotExist())
            .andExpect(jsonPath("$.data.conversationId").doesNotExist());
        mvc.perform(get(CASE+k).with(user(""+x))).andExpect(status().isForbidden());
    }

    @Autowired cn.tcm.platform.messaging.application.DeletedChatCleanup cleanup;

    @Test void cleanupRequiresBothSidesGraceAndEvidenceRelease() throws Exception{
        long a=account(),b=account(),c=open(a,b);
        follow(b,a);
        var first=send(a,c,"grace-001","preserved");
        var next=send(a,c,"grace-002","removed");
        String k=command(b,REPORT,Map.of("conversationId",""+c,"messageIds",java.util.List.of(first.id()),"reasonCode","SPAM"),200);
        chat.clear(b,c,next.seqNo(),false);
        chat.clear(a,c,next.seqNo(),true);
        cleanup.clean();
        assertThat(sql.count("SELECT COUNT(*) FROM dm_messages WHERE conversation_id=? AND purge_after_at IS NOT NULL",c)).isZero();
        chat.clear(a,c,next.seqNo(),false);
        cleanup.clean();
        assertThat(sql.count("SELECT COUNT(*) FROM dm_messages WHERE conversation_id=? AND purge_after_at>UTC_TIMESTAMP()+INTERVAL 29 DAY",c)).isEqualTo(2);
        sql.db.update("UPDATE dm_messages SET purge_after_at=UTC_TIMESTAMP()-INTERVAL 1 DAY WHERE conversation_id=?",c);
        cleanup.clean();cleanup.clean();
        assertThat(sql.count("SELECT COUNT(*) FROM dm_messages WHERE conversation_id=? AND content_text IS NOT NULL",c)).isOne();
        assertThat(sql.count("SELECT COUNT(*) FROM dm_evidence_snapshots WHERE case_id=? AND payload='preserved'",k)).isOne();
        long handler=officer();
        step(handler,k,1,"claim",0,200);
        step(handler,k,2,"reject",0,200);
        sql.db.update("UPDATE dm_governance_cases SET closed_at=UTC_TIMESTAMP()-INTERVAL 181 DAY WHERE id=?",k);
        maintenance.run();cleanup.clean();
        assertThat(sql.count("SELECT COUNT(*) FROM dm_messages WHERE conversation_id=? AND content_text IS NOT NULL",c)).isZero();
    }

    @Test void requestReportAndSplitEvidencePermission() throws Exception{
        long a=account(),b=account(),c=open(a,b),limited=account(),handler=officer();
        send(a,c,"spam-req1","hello");
        long role=sql.insert("INSERT INTO sys_roles(code,name,description) VALUES(?, 'fixture','fixture')","M9_"+limited);
        sql.db.update("INSERT INTO sys_role_permissions(role_id,permission_id) SELECT ?,id FROM sys_permissions WHERE code='message:case:manage'",role);
        sql.db.update("INSERT INTO sys_user_roles(user_id,role_id) VALUES(?,?)",limited,role);
        String k=command(b,REPORT,Map.of("conversationId",""+c,"requestId",""+pending(b),"blockAlso",true,"reasonCode","SPAM"),200);
        assertThat(service.blocks(b)).extracting(Peer::id).containsExactly(""+a);
        step(limited,k,1,"claim",0,200);
        String path=CASE+k+"/evidence/"+sql.count("SELECT MIN(id) FROM dm_evidence_snapshots WHERE case_id=?",k);
        mvc.perform(get(CASE+k).with(user(""+limited))).andExpect(status().isOk()).andExpect(jsonPath("$.data.evidence").doesNotExist());
        mvc.perform(get(path).with(user(""+limited))).andExpect(status().isForbidden());
        sql.db.update("DELETE FROM sys_user_roles WHERE user_id=? AND role_id=?",limited,role);
        step(handler,k,2,"claim",0,200);
        mvc.perform(get(path).with(user(""+handler))).andExpect(status().isOk());
    }

    @Test @Transactional(propagation=org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void reportAndRecallSerializeOnBothMembers() throws Exception {
        String schema=sql.db.queryForObject("SELECT DATABASE()",String.class);
        org.junit.jupiter.api.Assumptions.assumeTrue(schema!=null && schema.matches("qa_q0_[a-f0-9]{32}") && schema.equals(System.getenv("TCM_QA_TEST_SCHEMA")));
        long a=account(),b=account(),c=open(a,b);
        follow(b,a);
        var m=send(a,c,"race-case","race");
        var start=new CountDownLatch(1);
        var pool=Executors.newFixedThreadPool(2);
        try{
            var report=pool.submit(()->{
                start.await();
                return mvc.perform(post(REPORT).with(user(""+b)).contentType("application/json")
                    .header("Idempotency-Key","case-race").content(json.writeValueAsBytes(Map.of(
                      "conversationId",""+c,"messageIds",java.util.List.of(m.id()),"reasonCode","OTHER"))))
                    .andReturn().getResponse().getStatus();
            });
            var recall=pool.submit(()->{start.await();return chat.recall(a,Long.parseLong(m.id()),0L);});
            start.countDown();
            assertThat(recall.get(30,TimeUnit.SECONDS).status()).isEqualTo("RECALLED");
            int status=report.get(30,TimeUnit.SECONDS);
            assertThat(status).isIn(200,404);
            assertThat(sql.count("SELECT COUNT(*) FROM dm_evidence_snapshots WHERE source_message_id=? AND payload='race'",m.id()))
                    .isEqualTo(status==200?1:0);
            assertThat(sql.count("SELECT COUNT(*) FROM dm_governance_cases WHERE reporter_id=?",b)).isEqualTo(status==200?1:0);
        }finally{pool.shutdownNow();}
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
