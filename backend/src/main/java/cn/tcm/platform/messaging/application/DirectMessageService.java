package cn.tcm.platform.messaging.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.common.PageResult;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.messaging.domain.DirectText;
import cn.tcm.platform.messaging.infrastructure.DirectAccounts;
import cn.tcm.platform.messaging.infrastructure.DirectConversations;
import cn.tcm.platform.messaging.infrastructure.DirectConversations.ThreadState;
import cn.tcm.platform.messaging.infrastructure.DirectMessages;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;

import static cn.tcm.platform.content.ContentSupport.*;
import static cn.tcm.platform.messaging.application.DirectMessageTypes.*;
import static cn.tcm.platform.messaging.infrastructure.DirectAccounts.unavailable;

@Service
@Transactional(readOnly=true)
public class DirectMessageService {
    private final DirectAccounts accounts;
    private final DirectConversations threads;
    private final DirectMessages messages;
    private final ContentSupport sql;
    private final Clock clock;
    private final MessageSync sync;

    public DirectMessageService(DirectAccounts accounts, DirectConversations threads, DirectMessages messages,
                                ContentSupport sql, Clock clock, MessageSync sync) {
        this.sync=sync;
        this.accounts=accounts;
        this.threads=threads;
        this.messages=messages;
        this.sql=sql;
        this.clock=clock;
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC).truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
    }

    private boolean permitted(long actor, long target) {
        if (!accounts.reachable(actor,target)) return false;
        return switch (accounts.settings(target).dmScope()) {
            case EVERYONE -> true;
            case FOLLOWING -> accounts.follows(target,actor);
            case MUTUAL -> accounts.follows(target,actor) && accounts.follows(actor,target);
            case NOBODY -> false;
        };
    }

    private String action(long actor, ThreadState state, LocalDateTime at) {
        long peer = id(state.peer().id());
        if (!permitted(actor,peer)) return "UNAVAILABLE";
        if (state.incoming()) return "INCOMING";
        if (state.pendingFromMe()) return "WAIT";
        if (state.active()) return "CHAT";
        var previous = sql.db.queryForList("""
                SELECT cooldown_until FROM dm_requests
                WHERE conversation_id=? AND sender_id=? AND status='REJECTED' ORDER BY id DESC LIMIT 1
                """,LocalDateTime.class,state.id(),actor);
        if (!previous.isEmpty() && at.isBefore(previous.get(0))) return "WAIT";
        if (accounts.follows(peer,actor)) return "CHAT";
        return previous.isEmpty() ? "REQUEST" : "REQUEST_AGAIN";
    }

    private Conversation view(long actor, ThreadState s) {
        return new Conversation(sid(s.id()),s.peer(),action(actor,s,now()),s.lastActivity(),null);
    }

    public List<Conversation> recent(long actor, int page, int size) {
        accounts.active(actor,false);
        return threads.recent(actor,page,size);
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Conversation open(long actor, long peer, String key) {
        DirectText.checkKey(key);
        var pair = accounts.lock(actor,peer);
        if (!accounts.reachable(actor,peer) && sql.count("""
                SELECT COUNT(*) FROM dm_conversations WHERE user_low_id=? AND user_high_id=? AND last_seq>0
                """,pair.lowId(),pair.highId())==0) throw unavailable();
        long conversation = threads.open(pair);
        receipt(actor,"OPEN",key,DirectText.hash(sid(peer)),conversation,null);
        return view(actor,threads.state(actor,conversation));
    }

    /** Both accounts are locked. A conflicting receipt rolls back even a newly created empty thread. */
    private void receipt(long actor, String operation, String key, byte[] digest, long conversation, Long message) {
        sql.db.update("""
                INSERT INTO dm_command_receipts(actor_id,operation,request_key,request_hash,conversation_id,message_id)
                VALUES(?,?,?,?,?,?) ON DUPLICATE KEY UPDATE id=id
                """,actor,operation,key,digest,conversation,message);
        var saved = sql.row("""
                SELECT request_hash,conversation_id,message_id FROM dm_command_receipts
                WHERE actor_id=? AND operation=? AND request_key=?
                """,actor,operation,key);
        if (!Arrays.equals(digest,(byte[])saved.get("request_hash")) || number(saved.get("conversation_id"))!=conversation
                || !Objects.equals(saved.get("message_id"),message)) throw ApiException.conflict("该操作标识已用于其他内容");
    }

    public History history(long actor, long conversation, Long before, int limit) {
        accounts.active(actor,false);
        return messages.history(actor,view(actor,threads.state(actor,conversation)),before,limit);
    }

    private String text(Send input, String key) {
        if (input==null || !"TEXT".equals(input.messageType())) throw ApiException.invalid("仅支持文字消息");
        DirectText.checkKey(key);
        DirectText.clientId(input.clientMessageId());
        return DirectText.normalize(input.contentText());
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Message send(long actor,long conversation,String key,Send input) {
        String content = text(input,key);
        long peer = threads.peerId(actor,conversation);
        accounts.lock(actor,peer);
        var state = threads.state(actor,conversation);
        var at = now();
        String action = action(actor,state,at);
        if ("UNAVAILABLE".equals(action)) throw unavailable();
        var hash = DirectText.hash(content);
        String clientId=input.clientMessageId();
        byte[] digest=DirectText.hash(conversation+"\n"+clientId+"\n"+content);
        var existing=sql.db.queryForList("SELECT request_hash FROM dm_command_receipts WHERE actor_id=? AND operation='SEND' AND request_key=?",
                byte[].class,actor,key);
        if (!existing.isEmpty() && !Arrays.equals(existing.get(0),digest)) throw ApiException.conflict("该操作标识已用于其他内容");
        Message result = messages.replay(actor,conversation,clientId,hash);
        if (result==null) {
            if (!existing.isEmpty()) throw ApiException.missing();
            if ("INCOMING".equals(action)) throw ApiException.conflict("请先处理对方的消息请求");
            if ("WAIT".equals(action)) throw unavailable();
            boolean request = !"CHAT".equals(action);
            if (request) DirectText.validateRequest(content);
            messages.checkQuota(actor,hash,request,at);
            result=messages.append(actor,peer,conversation,state.seq(),clientId,hash,content,at,request);
            sync.emit(actor,"DM_NEW",conversation);
            sync.emit(peer,request?"DM_REQUEST_NEW":"DM_NEW",conversation);
        }
        receipt(actor,"SEND",key,digest,conversation,id(result.id()));
        return result;
    }

    public PageResult<Incoming> requests(long actor,String status,int page,int size) {
        accounts.active(actor,false);
        return threads.requests(actor,status,page,size);
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> decide(long actor,long request,String key,Decision input,boolean accept) {
        if (input.lockVersion()==null || input.lockVersion()<0 || (!accept && input.reply()!=null))
            throw ApiException.invalid("请求参数无效");
        DirectText.checkKey(key);
        String reply = input.reply()==null ? null : text(input.reply(),key);
        long sender = number(threads.incoming(actor,request).get("sender_id"));
        accounts.lock(actor,sender);
        var row = threads.incoming(actor,request);
        long conversation = number(row.get("conversation_id"));
        if (accept && !permitted(sender,actor)) throw unavailable();
        var digest = DirectText.hash(request+":"+accept+":"+input.lockVersion()+":"+
                (reply==null ? "" : input.reply().clientMessageId()+"\n"+reply));
        var result = map("conversationId",sid(conversation),"status",accept ? "ACCEPTED" : "REJECTED");
        if (key.equals(row.get("decision_key")) && Arrays.equals(digest,(byte[])row.get("decision_hash"))) return result;
        if (sql.count("SELECT COUNT(*) FROM dm_requests WHERE recipient_id=? AND decision_key=?",actor,key)>0)
            throw ApiException.conflict("请求标识已被使用");
        if (reply!=null && messages.replay(actor,conversation,input.reply().clientMessageId(),DirectText.hash(reply))!=null)
            throw ApiException.conflict("回复标识已被使用");
        threads.decide(conversation,request,input.lockVersion(),accept,key,digest,now());
        sync.emit(actor,"DM_REQUEST_CHANGED",conversation);
        if (accept) sync.emit(sender,"CONVERSATION_CHANGED",conversation);
        // Same transaction: a blocked, invalid or rate-limited reply rolls acceptance back.
        if (reply!=null) send(actor,conversation,key,input.reply());
        return result;
    }

    public Settings settings(long actor) {
        accounts.active(actor,false);
        return accounts.settings(actor);
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Settings changeScope(long actor, Scope scope, Long version) {
        var saved=accounts.changeScope(actor,scope,version);
        sync.emit(actor,"SETTINGS_CHANGED",null);
        return saved;
    }

    public List<Peer> blocks(long actor) {
        accounts.active(actor,false);
        return accounts.blocked(actor);
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void block(long actor,long peer,boolean add) {
        accounts.block(actor,peer,add,now());
        sync.emit(actor,"SETTINGS_CHANGED",null);
        sync.emit(peer,"PERMISSION_CHANGED",null);
    }
}
