package cn.tcm.platform.messaging.infrastructure;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.common.PageResult;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.messaging.domain.ConversationPair;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

import static cn.tcm.platform.content.ContentSupport.*;
import static cn.tcm.platform.messaging.application.DirectMessageTypes.*;

@Repository
public class DirectConversations {
    private final ContentSupport sql;

    public DirectConversations(ContentSupport sql) { this.sql = sql; }

    public long open(ConversationPair pair) {
        var rows = sql.db.queryForList("SELECT id FROM dm_conversations WHERE user_low_id=? AND user_high_id=?",
                Long.class, pair.lowId(), pair.highId());
        if (!rows.isEmpty()) return rows.get(0);
        long conversation = sql.insert("INSERT INTO dm_conversations(user_low_id,user_high_id,status) VALUES(?,?,'CLOSED')",
                pair.lowId(), pair.highId());
        for (long user : new long[]{pair.lowId(), pair.highId()}) {
            sql.db.update("INSERT INTO dm_participants(conversation_id,user_low_id,user_high_id,user_id) VALUES(?,?,?,?)",
                    conversation, pair.lowId(), pair.highId(), user);
        }
        return conversation;
    }

    public long peerId(long actor, long conversation) {
        return number(sql.row("""
                SELECT IF(user_low_id=user_id,user_high_id,user_low_id) peer_id
                FROM dm_participants WHERE conversation_id=? AND user_id=?
                """, conversation, actor).get("peer_id"));
    }

    public record ThreadState(long id, long seq, Peer peer, boolean active, boolean pendingFromMe,
                              boolean incoming, String lastActivity, boolean pinned) {}

    private static final String THREAD = """
            SELECT c.id,c.last_seq,c.status,p.pinned_at,p.last_activity_at,u.id peer_id,u.status account_status,u.nickname,u.avatar_path,
                r.sender_id request_sender
            FROM dm_participants p JOIN dm_conversations c ON c.id=p.conversation_id
            JOIN sys_users u ON u.id=IF(p.user_low_id=p.user_id,p.user_high_id,p.user_low_id)
            LEFT JOIN dm_requests r ON r.conversation_id=c.id AND r.pending_slot=1
            WHERE p.user_id=?
            """;

    private ThreadState state(long actor, Map<String,Object> row) {
        var sender = row.get("request_sender");
        return new ThreadState(number(row.get("id")),number(row.get("last_seq")),DirectAccounts.peer(row),
                "ACTIVE".equals(row.get("status")), sender!=null && number(sender)==actor,
                sender!=null && number(sender)!=actor, utc(row.get("last_activity_at")),row.get("pinned_at")!=null);
    }

    public ThreadState state(long actor, long id) {
        return state(actor, sql.row(THREAD+" AND c.id=?",actor,id));
    }

    public List<ThreadState> recipients(long actor,String q,int page) {
        return sql.db.queryForList(THREAD+"""
                AND c.status='ACTIVE' AND u.status='ACTIVE' AND LOCATE(?,u.nickname)>0
                AND (?<>'' OR (p.last_activity_at IS NOT NULL AND c.last_seq>p.hidden_before_seq))
                ORDER BY p.last_activity_at DESC,c.id DESC LIMIT 21 OFFSET ?
                """,actor,q,q,PageResult.offset(page,20)).stream().map(row->state(actor,row)).toList();
    }

    public List<Conversation> recent(long actor, int page, int size) {
        int offset = PageResult.offset(page,size);
        return sql.db.queryForList(THREAD+"""
                 AND p.last_activity_at IS NOT NULL AND c.last_seq>p.hidden_before_seq
                 ORDER BY (p.pinned_at IS NOT NULL) DESC,p.last_activity_at DESC,c.id DESC LIMIT ? OFFSET ?
                """,actor,size,offset).stream().map(row -> {
            var s = state(actor,row);
            return new Conversation(sid(s.id()), s.peer(), "OPEN", s.lastActivity(), null,s.pinned(),s.active());
        }).toList();
    }

    public PageResult<Incoming> requests(long actor, String status, int page, int size) {
        int offset = PageResult.offset(page,size);
        boolean pending = "PENDING".equals(status);
        if (!pending && !"PROCESSED".equals(status)) throw ApiException.invalid("请求筛选无效");
        String from = """
                FROM dm_requests r JOIN sys_users u ON u.id=r.sender_id
                JOIN dm_messages m ON m.id=r.first_message_id
                JOIN dm_participants p ON p.conversation_id=r.conversation_id AND p.user_id=r.recipient_id
                LEFT JOIN dm_message_hides h ON h.message_id=m.id AND h.user_id=p.user_id
                WHERE r.recipient_id=?
                """ + (pending ? " AND r.pending_slot=1 AND u.status='ACTIVE'" : " AND r.pending_slot IS NULL");
        long total = sql.count("SELECT COUNT(*) "+from, actor);
        var items = sql.db.queryForList("""
                SELECT r.id,r.conversation_id,r.status,r.created_at,r.lock_version,u.id peer_id,u.nickname,u.avatar_path,
                  u.status account_status,
                  IF(m.status='ACTIVE' AND h.id IS NULL AND m.seq_no>p.cleared_before_seq,IF(m.message_type='STICKER','[表情]',m.content_text),NULL) content_text
                """ + from + " ORDER BY r.id DESC LIMIT ? OFFSET ?",actor,size,offset).stream()
                .map(row -> new Incoming(sid(row.get("id")),sid(row.get("conversation_id")),DirectAccounts.peer(row),
                        (String)row.get("content_text"),utc(row.get("created_at")),(String)row.get("status"),
                        number(row.get("lock_version")))).toList();
        return new PageResult<>(page,size,total,items);
    }

    public Map<String,Object> incoming(long recipient, long request) {
        return sql.row("SELECT * FROM dm_requests WHERE id=? AND recipient_id=?",request,recipient);
    }

    public void decide(long conversation, long request, long version, boolean accept, String key, byte[] hash, java.time.LocalDateTime now) {
        int changed = sql.db.update("""
             UPDATE dm_requests SET status=?,decided_at=?,cooldown_until=?,decision_key=?,decision_hash=?,lock_version=lock_version+1
             WHERE id=? AND lock_version=? AND pending_slot=1
             """,accept ? "ACCEPTED" : "REJECTED",now,accept ? null : now.plusDays(cn.tcm.platform.messaging.application.MessageOperations.limit(sql,"cooldown")),key,hash,request,version);
        if (changed!=1) throw ApiException.conflict("请求已处理，请刷新");
        sql.db.update("UPDATE dm_conversations SET status=?,lock_version=lock_version+1 WHERE id=?",
                accept ? "ACTIVE" : "CLOSED",conversation);
        if (accept) sql.db.update("""
                UPDATE dm_participants p JOIN dm_conversations c ON c.id=p.conversation_id
                SET p.last_activity_at=c.last_message_at WHERE c.id=?
                """,conversation);
    }
}
