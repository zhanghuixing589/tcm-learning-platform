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

import cn.tcm.platform.messaging.infrastructure.ShareCatalog;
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
    private final ChatImages images;
    private final ShareCatalog catalog;

    public DirectMessageService(DirectAccounts accounts, DirectConversations threads, DirectMessages messages,
                                ContentSupport sql, Clock clock, MessageSync sync,ChatImages images,ShareCatalog catalog) {
        this.catalog=catalog;
        this.images=images;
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
        long restriction=sql.count("""
                SELECT COALESCE(MAX(severity),0) FROM dm_penalties
                WHERE user_id=? AND status='ACTIVE' AND starts_at<=? AND (ends_at IS NULL OR ends_at>?)
                """,actor,at,at);
        if(restriction>=3)return "UNAVAILABLE";
        if (state.pendingFromMe()) return "WAIT";
        if (state.active()) return "CHAT";
        var previous = sql.db.queryForList("""
                SELECT cooldown_until FROM dm_requests
                WHERE conversation_id=? AND sender_id=? AND status='REJECTED' ORDER BY id DESC LIMIT 1
                """,LocalDateTime.class,state.id(),actor);
        if (!previous.isEmpty() && at.isBefore(previous.get(0))) return "WAIT";
        if (accounts.follows(peer,actor)) return "CHAT";
        if(restriction==2)return "UNAVAILABLE";
        return previous.isEmpty() ? "REQUEST" : "REQUEST_AGAIN";
    }

    private Conversation view(long actor, ThreadState s) {
        return new Conversation(sid(s.id()),s.peer(),action(actor,s,now()),s.lastActivity(),null,s.pinned(),s.active());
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

    public List<Card> shares(long actor,String source,String type,String q,int page) {
        accounts.active(actor,false);
        return catalog.list(actor,source,type,q,page);
    }

    public Card card(long actor,long conversation,long message) {
        accounts.active(actor,false);
        Card value=messages.source(actor,conversation,message).share();
        if (value==null) throw ApiException.missing();
        return value;
    }

    public record Recipients(List<Conversation> items, boolean hasMore) {}

    public Recipients recipients(long actor,String q,int page) {
        accounts.active(actor,false);
        if (q.length()>100) throw ApiException.invalid("昵称过长");
        var rows=threads.recipients(actor,q.strip(),page);
        var items=rows.stream().limit(20).map(s->view(actor,s)).filter(c->"CHAT".equals(c.action())).toList();
        return new Recipients(items,rows.size()>20);
    }

    public History history(long actor, long conversation, Long before, int limit) {
        accounts.active(actor,false);
        return messages.history(actor,view(actor,threads.state(actor,conversation)),before,limit);
    }

    private String text(Send input, String key) {
        if (input==null || input.stickerId()!=null || input.share()!=null || input.attachmentId()!=null || input.replyToMessageId()!=null || !"TEXT".equals(input.messageType())) throw ApiException.invalid("仅支持文字消息");
        DirectText.checkKey(key);
        DirectText.clientId(input.clientMessageId());
        return DirectText.normalize(input.contentText());
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Message send(long actor,long conversation,String key,Send input) {
        return deliver(actor,conversation,key,input,false);
    }

    private Message deliver(long actor,long conversation,String key,Send input,boolean forward) {
        DirectText.checkKey(key);
        DirectText.clientId(input.clientMessageId());
        Long quote=input.replyToMessageId()==null ? null : id(input.replyToMessageId());
        Long image=null;
        String content=null;
        Share share=input.share();
        Long sticker=null;
        if ("STICKER".equals(input.messageType())) {
            if (input.contentText()!=null || input.attachmentId()!=null || share!=null || input.stickerId()==null)
                throw ApiException.invalid("表情格式无效");
            sticker=id(input.stickerId());
        } else if (input.stickerId()!=null) throw ApiException.invalid("消息格式无效");
        else if (share!=null) {
            if (!"SHARE".equals(input.messageType()) || input.contentText()!=null || input.attachmentId()!=null
                    || share.targetType()==null || !ShareCatalog.TYPES.contains(share.targetType()))
                throw ApiException.invalid("分享格式无效");
            id(share.targetId());
            if (share.targetVersionId()!=null) id(share.targetVersionId());
            if (share.note()!=null && !share.note().isBlank()) content=DirectText.normalize(share.note());
        } else if ("TEXT".equals(input.messageType()) && input.attachmentId()==null)
            content=DirectText.normalize(input.contentText());
        else if ("IMAGE".equals(input.messageType()) && input.contentText()==null)
            image=id(input.attachmentId());
        else throw ApiException.invalid("消息格式无效");
        long peer = threads.peerId(actor,conversation);
        accounts.lock(actor,peer);
        var state = threads.state(actor,conversation);
        var at = now();
        String action = action(actor,state,at);
        if ("UNAVAILABLE".equals(action)) throw unavailable();
        String payload=sticker!=null ? "\0STICKER:"+forward+":"+quote+":"+sticker : share!=null ? "\0SHARE:"+forward+":"+quote+":"+share.targetType()+":"+share.targetId()
                +":"+share.targetVersionId()+":"+(content==null?"":content) : image==null && quote==null && !forward ? content
                : "\0"+forward+":"+quote+":"+image+":"+content;
        var hash = DirectText.hash(payload);
        String clientId=input.clientMessageId();
        byte[] digest=DirectText.hash(conversation+"\n"+clientId+"\n"+payload);
        var existing=sql.db.queryForList("SELECT request_hash FROM dm_command_receipts WHERE actor_id=? AND operation='SEND' AND request_key=?",
                byte[].class,actor,key);
        if (!existing.isEmpty() && !Arrays.equals(existing.get(0),digest)) throw ApiException.conflict("该操作标识已用于其他内容");
        Message result = messages.replay(actor,conversation,clientId,hash);
        if (result==null) {
            if (!existing.isEmpty()) throw ApiException.missing();
            if ("INCOMING".equals(action)) throw ApiException.conflict("请先处理对方的消息请求");
            if ("WAIT".equals(action)) throw unavailable();
            boolean request = !"CHAT".equals(action);
            if ((forward || share!=null) && !state.active()) throw unavailable();
            if (request && (sticker!=null || share!=null || image!=null || quote!=null)) throw ApiException.invalid("请求仅支持纯文字");
            if (request) DirectText.validateRequest(content);
            if (quote!=null) messages.source(actor,conversation,quote);
            Card card=null;
            if (share!=null) {
                card=catalog.resolve(share.targetType(),id(share.targetId()),share.targetVersionId(),content);
                if (card.targetId()==null) throw ApiException.missing();
                if (card.updated()) throw ApiException.conflict("内容已更新，请重新选择");
            }
            if (sticker!=null) Stickers.requirePublished(sql,sticker);
            byte[] quota=sticker!=null ? DirectText.hash("STICKER:"+sticker) : card!=null ? DirectText.hash("SHARE:"+card.targetType()+":"+card.targetId()) : image==null ? DirectText.hash(content) : (byte[])sql.row(
                    "SELECT checksum FROM dm_attachments WHERE id=? AND "+(forward?"status='BOUND'":"status='TEMP' AND owner_id=?"),
                    forward ? new Object[]{image} : new Object[]{image,actor}).get("checksum");
            if(content!=null && content.codePointCount(0,content.length())>MessageOperations.limit(sql,request?"request":"text"))
                throw ApiException.invalid("文字超过当前规则长度上限");
            messages.checkQuota(actor,quota,request,image!=null || sticker!=null,at);
            long saved=messages.append(actor,peer,conversation,state.seq(),clientId,hash,card==null?content:null,at,request,quote,forward,quota,card,sticker);
            if (image!=null) images.bind(actor,image,conversation,saved,at,forward);
            result=messages.visible(actor,conversation,saved);
            sync.emit(actor,"DM_NEW",conversation);
            sync.emit(peer,request?"DM_REQUEST_NEW":"DM_NEW",conversation);
        }
        receipt(actor,"SEND",key,digest,conversation,id(result.id()));
        return result;
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public long batch(long actor,String key,Forward command) {
        DirectText.checkKey(key);
        long source=messages.thread(actor,id(command.messageIds().get(0)));
        accounts.active(actor,true);
        receipt(actor,"FORWARD",key,DirectText.hash(command.messageIds()+"|"+command.conversationIds()+"|"+(command.note()==null?"-":"+"+command.note())),source,null);
        return source;
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void forwardOne(long actor,long source,long target,String client,Long original,String note) {
        // The actor lock serializes source recall/hide/clear with the new send.
        accounts.lock(actor,threads.peerId(actor,target));
        if (sql.count("SELECT COUNT(*) FROM dm_command_receipts WHERE actor_id=? AND operation='SEND' AND request_key=?",
                actor,client)>0) return;
        if (!threads.state(actor,source).active() || !accounts.reachable(actor,threads.peerId(actor,source))) throw unavailable();
        Message m=original==null ? null : messages.source(actor,source,original);
        Card card=m==null?null:m.share();
        if (card!=null && card.targetId()==null) throw ApiException.missing();
        Share share=card==null?null:new Share(card.targetType(),card.targetId(),card.targetVersionId(),card.note());
        deliver(actor,target,client,m==null ? new Send(client,"TEXT",note)
                : new Send(client,m.messageType(),m.contentText(),m.attachmentId(),null,share,m.stickerId()),true);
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
