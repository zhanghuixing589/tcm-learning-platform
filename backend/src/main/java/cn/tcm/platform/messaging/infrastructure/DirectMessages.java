package cn.tcm.platform.messaging.infrastructure;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.community.application.CommunityRateLimitException;
import cn.tcm.platform.content.ContentSupport;
import org.springframework.stereotype.Repository;

import java.time.*;
import java.util.*;

import static cn.tcm.platform.content.ContentSupport.*;
import static cn.tcm.platform.messaging.application.DirectMessageTypes.*;

@Repository
public class DirectMessages {
    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    private final ContentSupport sql;

    public DirectMessages(ContentSupport sql) { this.sql = sql; }

    private static Message message(Map<String,Object> row) {
        return new Message(sid(row.get("id")), sid(row.get("conversation_id")), sid(row.get("seq_no")),
                sid(row.get("sender_id")), "TEXT", "ACTIVE", (String)row.get("content_text"), utc(row.get("created_at")));
    }

    private static final String VISIBLE = """
            FROM dm_messages m JOIN dm_participants p ON p.conversation_id=m.conversation_id AND p.user_id=?
            LEFT JOIN dm_message_hides h ON h.message_id=m.id AND h.user_id=p.user_id
            LEFT JOIN dm_requests r ON r.first_message_id=m.id
            WHERE m.conversation_id=? AND m.status='ACTIVE' AND m.message_type='TEXT'
              AND m.seq_no>p.cleared_before_seq AND h.id IS NULL
              AND (r.id IS NULL OR r.status='ACCEPTED' OR m.sender_id=p.user_id)
            """;

    public History history(long actor, Conversation conversation, Long before, int limit) {
        if (limit<1 || limit>100 || (before!=null && before<1)) throw ApiException.invalid("无效的消息分页");
        var records = sql.db.queryForList("SELECT m.* " + VISIBLE
                + " AND (? IS NULL OR m.seq_no<?) ORDER BY m.seq_no DESC LIMIT ?",
                actor, id(conversation.id()), before, before, limit+1);
        boolean more = records.size()>limit;
        var page = new ArrayList<Message>();
        for (int i=Math.min(records.size(),limit)-1; i>=0; i--) page.add(message(records.get(i)));
        return new History(conversation, page, more ? page.get(0).seqNo() : null, more);
    }

    public Message replay(long actor, long conversation, String key, byte[] hash) {
        var rows = sql.db.queryForList("""
                SELECT id,conversation_id,payload_hash FROM dm_messages WHERE sender_id=? AND client_message_id=?
                """, actor, key);
        if (rows.isEmpty()) return null;
        var row = rows.get(0);
        if (number(row.get("conversation_id"))!=conversation || !Arrays.equals(hash,(byte[])row.get("payload_hash")))
            throw ApiException.conflict("消息标识已用于其他内容");
        return message(sql.row("SELECT m.* " + VISIBLE + " AND m.id=?", actor, conversation, row.get("id")));
    }

    /** All sends by one user are serialized on that user's account, including across conversations. */
    public void checkQuota(long sender, byte[] hash, boolean request, LocalDateTime now) {
        var window = sql.db.queryForList("""
            SELECT created_at,payload_hash FROM dm_messages
            WHERE sender_id=? AND created_at>? AND message_type='TEXT' ORDER BY created_at
            """, sender, now.minusMinutes(1));
        var same = window.stream().filter(r -> Arrays.equals((byte[])r.get("payload_hash"),hash)).toList();
        if (window.size()>=30) throw waitFor(now, window.get(window.size()-30));
        if (same.size()>=3) throw waitFor(now, same.get(same.size()-3));
        if (request) {
            var midnight = now.atOffset(ZoneOffset.UTC).atZoneSameInstant(SHANGHAI).toLocalDate().atStartOfDay(SHANGHAI);
            if (sql.count("SELECT COUNT(DISTINCT recipient_id) FROM dm_requests WHERE sender_id=? AND created_at>=?",
                    sender, LocalDateTime.ofInstant(midnight.toInstant(), ZoneOffset.UTC))>=10) {
                throw new CommunityRateLimitException(Duration.between(now.toInstant(ZoneOffset.UTC),
                        midnight.plusDays(1).toInstant()).toSeconds()+1);
            }
        }
    }

    private CommunityRateLimitException waitFor(LocalDateTime now, Map<String,Object> first) {
        var until = Instant.parse(utc(first.get("created_at"))).plusSeconds(60);
        return new CommunityRateLimitException(Duration.between(now.toInstant(ZoneOffset.UTC), until).toSeconds()+1);
    }

    public Message append(long actor, long peer, long conversation, long lastSeq, String key, byte[] hash,
                          String text, LocalDateTime now, boolean request) {
        long seq = lastSeq+1;
        long messageId = sql.insert("""
              INSERT INTO dm_messages(conversation_id,seq_no,sender_id,client_message_id,payload_hash,message_type,content_text,created_at)
              VALUES(?,?,?,?,?,'TEXT',?,?)
              """, conversation, seq, actor, key, hash, text, now);
        if (request) {
            sql.db.update("""
                    INSERT INTO dm_requests(conversation_id,sender_id,recipient_id,first_message_id,created_at)
                    VALUES(?,?,?,?,?)
                    """, conversation, actor, peer, messageId, now);
        }
        int changed = sql.db.update("""
                UPDATE dm_conversations SET last_message_id=?,last_message_at=?,last_seq=?,status=?,lock_version=lock_version+1
                WHERE id=? AND last_seq=?
                """, messageId, now, seq, request ? "REQUESTING" : "ACTIVE", conversation, lastSeq);
        if (changed!=1) throw ApiException.conflict("会话已更新，请重新加载");
        sql.db.update("""
                UPDATE dm_participants SET last_activity_at=? WHERE conversation_id=? AND (user_id=? OR ?=0)
                """, now, conversation, actor, request ? 1 : 0);
        return new Message(sid(messageId),sid(conversation),sid(seq),sid(actor),"TEXT","ACTIVE",text,utc(now));
    }
}
