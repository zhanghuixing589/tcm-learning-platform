package cn.tcm.platform.messaging.infrastructure;
import static cn.tcm.platform.messaging.application.MessageOperations.limit;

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

    private final ShareCatalog catalog;

    public DirectMessages(ContentSupport sql,ShareCatalog catalog) {
        this.sql=sql;
        this.catalog=catalog;
    }

    private static final String SELECT = """
            SELECT m.*,st.id visible_sticker,s.target_type,s.target_id,s.target_version_id,s.note,a.id attachment_id,p.user_id viewer,q.id quoted,q.status quote_status,
              q.message_type quote_type,q.content_text quote_text
            FROM dm_messages m JOIN dm_participants p ON p.conversation_id=m.conversation_id AND p.user_id=?
            LEFT JOIN dm_stickers st ON st.id=m.sticker_id AND st.status<>'BLOCKED'
            LEFT JOIN dm_message_shares s ON s.message_id=m.id
            LEFT JOIN dm_attachments a ON a.message_id=m.id AND a.status='BOUND'
            LEFT JOIN dm_message_hides h ON h.message_id=m.id AND h.user_id=p.user_id
            LEFT JOIN dm_requests r ON r.first_message_id=m.id
            LEFT JOIN dm_messages q ON q.id=m.reply_to_message_id AND q.conversation_id=m.conversation_id
              AND q.seq_no>p.cleared_before_seq
              AND NOT EXISTS(SELECT 1 FROM dm_message_hides x WHERE x.message_id=q.id AND x.user_id=p.user_id)
              AND NOT EXISTS(SELECT 1 FROM dm_requests x WHERE x.first_message_id=q.id AND x.status<>'ACCEPTED')
            WHERE m.conversation_id=? AND m.message_type IN ('TEXT','IMAGE','SHARE','STICKER')
              AND m.seq_no>p.cleared_before_seq AND h.id IS NULL
              AND (r.id IS NULL OR r.status='ACCEPTED' OR m.sender_id=p.user_id)
            """;

    private Message message(Map<String,Object> row) {
        boolean active="ACTIVE".equals(row.get("status"));
        Quote quote=null;
        if (active && row.get("reply_to_message_id")!=null) {
            var state=(String) row.get("quote_status");
            quote=state==null ? new Quote(null,"UNAVAILABLE",null)
                    : new Quote(sid(row.get("quoted")),state,!"ACTIVE".equals(state) ? null :
                    "SHARE".equals(row.get("quote_type")) ? "[站内分享]" :
                    "STICKER".equals(row.get("quote_type")) ? "[表情]" : "IMAGE".equals(row.get("quote_type")) ? "[图片]" : (String)row.get("quote_text"));
        }
        Card card=active && row.get("target_type")!=null ? catalog.resolve(sid(row.get("target_type")),
                number(row.get("target_id")),sid(row.get("target_version_id")),sid(row.get("note"))) : null;
        return new Message(sid(row.get("id")),sid(row.get("conversation_id")),sid(row.get("seq_no")),
                sid(row.get("sender_id")),(String)row.get("message_type"),(String)row.get("status"),
                active ? (String)row.get("content_text") : null,utc(row.get("created_at")),
                active && row.get("attachment_id")!=null ? sid(row.get("attachment_id")) : null,quote,
                number(row.get("lock_version")),!active && "TEXT".equals(row.get("message_type")) && row.get("viewer").equals(row.get("sender_id"))
                        ? utc(row.get("purge_after_at")) : null,card,active ? sid(row.get("visible_sticker")) : null);
    }

    public Message visible(long actor,long conversation,long message) {
        return message(sql.row(SELECT+" AND m.id=?",actor,conversation,message));
    }

    public Message source(long actor,long conversation,long message) {
        return message(sql.row(SELECT+" AND m.id=? AND m.status='ACTIVE' AND (r.id IS NULL OR r.status='ACCEPTED')",
                actor,conversation,message));
    }

    public long thread(long actor,long message) {
        return number(sql.row("""
                SELECT m.conversation_id FROM dm_messages m JOIN dm_participants p ON p.conversation_id=m.conversation_id
                WHERE p.user_id=? AND m.id=?
                """,actor,message).get("conversation_id"));
    }

    public List<Message> search(long actor,long conversation,String q,LocalDate from,LocalDate to,String type,Long cursor) {
        if (q.length()>2000 || (!Set.of("","TEXT","IMAGE","SHARE","STICKER").contains(type) && !ShareCatalog.TYPES.contains(type)) || (cursor!=null && cursor<1)
                || (from!=null && to!=null && from.isAfter(to))) throw ApiException.invalid("查找条件无效");
        var args=new ArrayList<Object>(List.of(actor,conversation));
        String where=" AND m.status='ACTIVE'";
        if (!q.isBlank()) {
            args.add(q);
            args.add(q);
            where+=" AND (LOCATE(?,m.content_text)>0 OR LOCATE(?,s.note)>0 OR (s.id IS NOT NULL AND ("
                    +catalog.matchesTitle(args,q)+")))";
        }
        if (ShareCatalog.TYPES.contains(type)) {where+=" AND s.target_type=?";args.add(type);}
        else if (!type.isEmpty()) { where+=" AND m.message_type=?"; args.add(type); }
        if (from!=null) { where+=" AND m.created_at>=?"; args.add(midnight(from)); }
        if (to!=null) { where+=" AND m.created_at<?"; args.add(midnight(to.plusDays(1))); }
        if (cursor!=null) { where+=" AND m.seq_no<?"; args.add(cursor); }
        return sql.db.queryForList(SELECT+where+" ORDER BY m.seq_no DESC LIMIT 30",args.toArray())
                .stream().map(this::message).toList();
    }

    private LocalDateTime midnight(LocalDate day) {
        return LocalDateTime.ofInstant(day.atStartOfDay(SHANGHAI).toInstant(),ZoneOffset.UTC);
    }

    public History history(long actor, Conversation conversation, Long before, int limit) {
        if (limit<1 || limit>100 || (before!=null && before<1)) throw ApiException.invalid("无效的消息分页");
        var records = sql.db.queryForList(SELECT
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
        return message(sql.row(SELECT + " AND m.id=?", actor, conversation, row.get("id")));
    }

    /** All sends by one user are serialized on that user's account, including across conversations. */
    public void checkQuota(long sender, byte[] hash, boolean request, boolean image, LocalDateTime now) {
        var window = sql.db.queryForList("""
            SELECT created_at,message_type,COALESCE(quota_hash,payload_hash) payload_hash FROM dm_messages
            WHERE sender_id=? AND created_at>? ORDER BY created_at
            """, sender, now.minusMinutes(1));
        var same = window.stream().filter(r -> Arrays.equals((byte[])r.get("payload_hash"),hash)).toList();
        var channel=window.stream().filter(r->image==Set.of("IMAGE","STICKER").contains(r.get("message_type"))).toList();
        int rate=limit(sql,image?"images":"minute"), repeat=limit(sql,"repeat");
        if (channel.size()>=rate) throw waitFor(now,channel.get(channel.size()-rate));
        if (same.size()>=repeat) throw waitFor(now, same.get(same.size()-repeat));
        if (request) {
            var midnight = now.atOffset(ZoneOffset.UTC).atZoneSameInstant(SHANGHAI).toLocalDate().atStartOfDay(SHANGHAI);
            if (sql.count("SELECT COUNT(DISTINCT recipient_id) FROM dm_requests WHERE sender_id=? AND created_at>=?",
                    sender, LocalDateTime.ofInstant(midnight.toInstant(), ZoneOffset.UTC))>=limit(sql,"daily")) {
                throw new CommunityRateLimitException(Duration.between(now.toInstant(ZoneOffset.UTC),
                        midnight.plusDays(1).toInstant()).toSeconds()+1);
            }
        }
    }

    private CommunityRateLimitException waitFor(LocalDateTime now, Map<String,Object> first) {
        var until = Instant.parse(utc(first.get("created_at"))).plusSeconds(60);
        return new CommunityRateLimitException(Duration.between(now.toInstant(ZoneOffset.UTC), until).toSeconds()+1);
    }

    public long append(long actor, long peer, long conversation, long lastSeq, String key, byte[] hash,
                          String text, LocalDateTime now, boolean request, Long quote, boolean forwarded, byte[] quotaHash, Card share, Long sticker) {
        long seq = lastSeq+1;
        long messageId = sql.insert("""
              INSERT INTO dm_messages(conversation_id,seq_no,sender_id,client_message_id,payload_hash,message_type,content_text,created_at,reply_to_message_id,forwarded,quota_hash,sticker_id)
              VALUES(?,?,?,?,?,?,?,?,?,?,?,?)
              """, conversation, seq, actor, key, hash, sticker!=null?"STICKER":share!=null?"SHARE":text==null?"IMAGE":"TEXT",text,now,quote,forwarded,quotaHash,sticker);
        if (share!=null) sql.db.update("""
                INSERT INTO dm_message_shares(message_id,target_type,target_id,target_version_id,note)
                VALUES(?,?,?,?,?)
                """,messageId,share.targetType(),share.targetId(),share.targetVersionId(),share.note());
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
        return messageId;
    }
}
