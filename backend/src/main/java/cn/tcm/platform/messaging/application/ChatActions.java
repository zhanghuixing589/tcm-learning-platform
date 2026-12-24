package cn.tcm.platform.messaging.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.messaging.domain.DirectText;
import cn.tcm.platform.messaging.infrastructure.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

import java.time.*;
import java.util.*;

import static cn.tcm.platform.content.ContentSupport.*;
import static cn.tcm.platform.messaging.application.DirectMessageTypes.*;

@Service
@Transactional(isolation=Isolation.READ_COMMITTED)
public class ChatActions {
    private final DirectAccounts accounts;
    private final DirectConversations threads;
    private final DirectMessages messages;
    private final DirectMessageService service;
    private final ContentSupport sql;
    private final Clock clock;
    private final MessageSync sync;

    public ChatActions(DirectAccounts accounts,DirectConversations threads,DirectMessages messages,
                       DirectMessageService service,ContentSupport sql,Clock clock,MessageSync sync) {
        this.accounts=accounts;
        this.threads=threads;
        this.messages=messages;
        this.service=service;
        this.sql=sql;
        this.clock=clock;
        this.sync=sync;
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC).truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
    }

    @Transactional(readOnly=true)
    public List<Message> search(long actor,long thread,String q,LocalDate from,LocalDate to,String type,Long cursor) {
        accounts.active(actor,false);
        threads.peerId(actor,thread);
        return messages.search(actor,thread,q,from,to,type,cursor);
    }

    @Transactional(readOnly=true)
    public History around(long actor,long thread,long message,int limit) {
        accounts.active(actor,false);
        var item=messages.visible(actor,thread,message);
        return service.history(actor,thread,id(item.seqNo())+1,limit);
    }

    public boolean pin(long actor,long thread,Boolean enabled) {
        if (enabled==null) throw ApiException.invalid("缺少置顶选项");
        accounts.active(actor,true);
        var state=threads.state(actor,thread);
        if (enabled==state.pinned()) return enabled;
        if (enabled && (state.lastActivity()==null || sql.count(
                "SELECT COUNT(*) FROM dm_participants WHERE user_id=? AND pinned_at IS NOT NULL",actor)>=5))
            throw ApiException.conflict("只能置顶已有消息的会话，最多 5 个");
        sql.db.update("UPDATE dm_participants SET pinned_at=? WHERE user_id=? AND conversation_id=?",
                enabled?now():null,actor,thread);
        sync.emit(actor,"CONVERSATION_CHANGED",thread);
        return enabled;
    }

    public String clear(long actor,long thread,String through,boolean hide) {
        accounts.active(actor,true);
        long seq=id(through);
        var state=threads.state(actor,thread);
        if (seq>state.seq() || state.lastActivity()==null) throw ApiException.invalid("会话范围无效");
        String update=hide ? "hidden_before_seq=GREATEST(hidden_before_seq,?),pinned_at=NULL"
                : "cleared_before_seq=GREATEST(cleared_before_seq,?)";
        sql.db.update("UPDATE dm_participants SET "+update+",manual_unread=IF(?,0,manual_unread) WHERE user_id=? AND conversation_id=?",
                seq,state.seq()==seq,actor,thread);
        sync.emit(actor,"CONVERSATION_CHANGED",thread);
        return through;
    }

    public boolean remove(long actor,long message) {
        accounts.active(actor,true);
        long thread=messages.thread(actor,message);
        messages.visible(actor,thread,message);
        sql.db.update("INSERT INTO dm_message_hides(conversation_id,message_id,user_id) VALUES(?,?,?)",thread,message,actor);
        sync.emit(actor,"CONVERSATION_CHANGED",thread);
        return true;
    }

    public Message recall(long actor,long message,Long version) {
        long thread=messages.thread(actor,message);
        long peer=threads.peerId(actor,thread);
        accounts.lock(actor,peer);
        var m=messages.source(actor,thread,message);
        if (!m.senderId().equals(sid(actor))) throw ApiException.missing();
        var at=now();
        if (version==null || version!=m.lockVersion() || !at.toInstant(ZoneOffset.UTC).isBefore(Instant.parse(m.createdAt()).plusSeconds(MessageOperations.limit(sql,"recall"))))
            throw ApiException.conflict("消息已变更或超过两分钟");
        sql.db.update("""
                UPDATE dm_messages SET sticker_id=NULL,status='RECALLED',recalled_at=?,purge_after_at=?,lock_version=lock_version+1
                WHERE id=?
                """,at,m.contentText()==null?null:at.plusMinutes(5),message);
        if ("SHARE".equals(m.messageType())) sql.db.update("DELETE FROM dm_message_shares WHERE message_id=?",message);
        sync.emit(actor,"DM_RECALLED",thread);
        sync.emit(peer,"DM_RECALLED",thread);
        return messages.visible(actor,thread,message);
    }

    public String reedit(long actor,long message) {
        accounts.active(actor,true);
        messages.visible(actor,messages.thread(actor,message),message);
        return (String)sql.row("""
                SELECT content_text FROM dm_messages WHERE id=? AND sender_id=? AND status='RECALLED'
                AND message_type='TEXT' AND purge_after_at>? AND content_text IS NOT NULL
                """,message,actor,now()).get("content_text");
    }

    private static void validate(List<String> ids,int limit) {
        if (ids==null || ids.isEmpty() || ids.size()>limit || ids.stream().map(ContentSupport::id).distinct().count()!=ids.size())
            throw ApiException.invalid("请选择不重复的消息和目标，当前项上限为 "+limit+"");
    }

    // Each delivery commits independently. A replay walks the same manifest and skips committed receipts.
    @Transactional(propagation=Propagation.SUPPORTS)
    public List<Outcome> forward(long actor,String key,Forward command) {
        validate(command.messageIds(),MessageOperations.limit(sql,"forward"));
        validate(command.conversationIds(),MessageOperations.limit(sql,"threads"));
        String note=command.note()==null || command.note().isBlank()?null:DirectText.normalize(command.note());
        long source=service.batch(actor,key,command);
        var items=new ArrayList<>(command.messageIds());
        if (note!=null) items.add(null);
        var results=new ArrayList<Outcome>();
        for (String dest:command.conversationIds()) {
            boolean blocked=false;
            for (String item:items) {
                if (blocked) {
                    results.add(new Outcome(dest,item,false,"等待前一条成功"));
                    continue;
                }
                String client=HexFormat.of().formatHex(DirectText.hash(actor+"|"+key+"|"+dest+"|"+item));
                try {
                    service.forwardOne(actor,source,id(dest),client,item==null?null:id(item),note);
                    results.add(new Outcome(dest,item,true,null));
                } catch (ApiException e) {
                    results.add(new Outcome(dest,item,false,e.getMessage()));
                    blocked=true;
                }
            }
        }
        return results;
    }
}
