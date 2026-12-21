package cn.tcm.platform.messaging.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.messaging.infrastructure.DirectConversations;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;

@Service
public class UnreadService {
    private final ContentSupport sql;
    private final MessageSync sync;
    private final DirectConversations threads;
    private final ObjectMapper json;
    public UnreadService(ContentSupport sql,MessageSync sync,DirectConversations threads,ObjectMapper json) {
        this.sql=sql; this.sync=sync; this.threads=threads; this.json=json;
    }

    private static final String INCOMING="""
        FROM dm_participants p JOIN dm_conversations c ON c.id=p.conversation_id
        JOIN dm_messages m ON m.conversation_id=p.conversation_id AND m.sender_id<>p.user_id
        LEFT JOIN dm_requests r ON r.first_message_id=m.id
        LEFT JOIN dm_message_hides h ON h.user_id=p.user_id AND h.message_id=m.id
        WHERE p.user_id=? AND m.status='ACTIVE' AND h.id IS NULL
         AND m.seq_no>GREATEST(p.cleared_before_seq,p.hidden_before_seq)
         AND NOT EXISTS(SELECT 1 FROM user_blocks b WHERE b.released_at IS NULL
          AND ((b.blocker_id=p.user_id AND b.blocked_id=m.sender_id)
           OR (b.blocked_id=p.user_id AND b.blocker_id=m.sender_id)))
        """;
    private static final String CHAT=" AND c.status='ACTIVE' AND (r.id IS NULL OR r.status='ACCEPTED') ";

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Map<String,Object> summary(long user) {
        long version=sync.head(user);
        long requests=sql.count("SELECT COUNT(*) "+INCOMING+"""
             AND r.status='PENDING' AND EXISTS(SELECT 1 FROM sys_users u WHERE u.id=m.sender_id AND u.status='ACTIVE')
            """,user);
        var chats=new LinkedHashMap<String,Object>();
        long total=requests;
        var rows=sql.db.queryForList("""
            SELECT p.conversation_id,COUNT(*) amount,MIN(m.seq_no) first_seq,
             IF(p.mute_forever OR p.muted_until>UTC_TIMESTAMP(3),1,0) quiet
            """+INCOMING+CHAT+"""
             AND m.seq_no>p.last_read_seq AND NOT EXISTS(
               SELECT 1 FROM JSON_TABLE(p.read_ranges,'$[*]' COLUMNS(
               lo BIGINT PATH '$[0]', hi BIGINT PATH '$[1]')) span WHERE m.seq_no BETWEEN span.lo AND span.hi)
             GROUP BY p.conversation_id,p.mute_forever,p.muted_until
            """,user);
        for(var row:rows) {
            boolean quiet=number(row.get("quiet"))==1;
            long amount=number(row.get("amount"));
            if(!quiet) total+=amount;
            chats.put(sid(row.get("conversation_id")),map("count",amount,"muted",quiet,"firstSeq",sid(row.get("first_seq"))));
        }
        var marked=sql.db.queryForList("""
             SELECT p.conversation_id FROM dm_participants p JOIN dm_conversations c ON c.id=p.conversation_id
             WHERE p.user_id=? AND p.manual_unread=1 AND c.status='ACTIVE'
             AND NOT EXISTS(SELECT 1 FROM user_blocks b WHERE b.released_at IS NULL
              AND ((b.blocker_id=p.user_low_id AND b.blocked_id=p.user_high_id)
               OR (b.blocker_id=p.user_high_id AND b.blocked_id=p.user_low_id)))
            """,String.class,user);
        long notices=0;
        var categories=new TreeMap<String,Long>();
        var subs=new TreeMap<String,Map<String,Long>>();
        for(var row:sql.db.queryForList("""
            SELECT COALESCE(category,'LEGACY') cat,COALESCE(subcategory,kind) sub,COUNT(*) amount
            FROM user_notifications WHERE user_id=? AND hidden_at IS NULL AND read_at IS NULL
             AND (expires_at IS NULL OR expires_at>UTC_TIMESTAMP(3)) GROUP BY cat,sub
            """,user)) {
            long amount=number(row.get("amount"));
            String cat=(String)row.get("cat");
            categories.merge(cat,amount,Long::sum);
            subs.computeIfAbsent(cat,k->new TreeMap<>()).put((String)row.get("sub"),amount);
            notices+=amount;
        }
        return map("version",sid(version),"dmCount",total,"requestCount",requests,"conversations",chats,
                "manualUnread",marked,"notificationCount",notices,"byCategory",categories,"bySubcategory",subs);
    }

    public record Range(String from,String to) {}
    public record Progress(List<Range> visibleRanges,String readThroughSeq,Boolean manualUnread) {}

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> mark(long user,long thread,Progress input) {
        threads.peerId(user,thread);
        var row=sql.row("""
            SELECT p.last_read_seq,p.read_ranges,p.manual_unread,c.last_seq FROM dm_participants p
            JOIN dm_conversations c ON c.id=p.conversation_id WHERE p.user_id=? AND p.conversation_id=? FOR UPDATE
            """,user,thread);
        long previous=number(row.get("last_read_seq")), head=previous;
        boolean manual=Boolean.parseBoolean(row.get("manual_unread").toString()) || "1".equals(sid(row.get("manual_unread")));
        var ranges=new ArrayList<long[]>();
        try { ranges.addAll(Arrays.asList(json.readValue(row.get("read_ranges").toString(),long[][].class))); }
        catch(java.io.IOException e) { throw new IllegalStateException("Invalid read state"); }
        String old=Arrays.deepToString(ranges.toArray());
        var visible=input.visibleRanges();
        if(visible!=null) {
            if(visible.isEmpty() || visible.size()>100 || input.readThroughSeq()!=null) throw invalid();
            for(var span:visible) {
                if(span==null) throw invalid();
                long lo=id(span.from()), hi=id(span.to());
                if(hi<lo || hi-lo>=100 || sql.count("SELECT COUNT(*) "+INCOMING+CHAT+
                        " AND p.conversation_id=? AND m.seq_no BETWEEN ? AND ?",user,thread,lo,hi)!=hi-lo+1) throw invalid();
                ranges.add(new long[]{lo,hi});
            }
        } else if(input.readThroughSeq()!=null) {
            long through=id(input.readThroughSeq());
            if(through>number(row.get("last_seq"))) throw invalid();
            head=Math.max(head,through);
        } else if(input.manualUnread()==null) throw invalid();
        ranges.sort(Comparator.comparingLong(r->r[0]));
        var merged=new ArrayList<long[]>();
        // Own messages require no acknowledgement. Compact only up to the first unseen incoming row.
        Long gap=null;
        for(var r:ranges) {
            if(r[0]>head+1 && gap==null) {
                gap=sql.db.queryForObject("""
                    SELECT MIN(seq_no) FROM dm_messages WHERE conversation_id=? AND sender_id<>?
                      AND seq_no>? AND seq_no<?
                    """,Long.class,thread,user,head,r[0]);
                if(gap==null) head=r[0]-1;
            }
            if(r[0]<=head+1) head=Math.max(head,r[1]);
            else if(merged.isEmpty() || merged.get(merged.size()-1)[1]+1<r[0]) merged.add(r);
            else {
                long[] last=merged.get(merged.size()-1);
                last[1]=Math.max(last[1],r[1]);
            }
        }
        String updated=Arrays.deepToString(merged.toArray());
        boolean flag=input.manualUnread()==null?manual:input.manualUnread();
        if(previous!=head || !old.equals(updated) || manual!=flag) {
            sql.db.update("""
                UPDATE dm_participants SET read_ranges=?,last_read_seq=?,manual_unread=?,lock_version=lock_version+1
                WHERE user_id=? AND conversation_id=?
                """,updated,head,flag,user,thread);
            sync.emit(user,"SELF_READ_SYNC",thread);
        }
        return map("version",sid(sync.head(user)),"manualUnread",flag,"readThroughSeq",sid(head));
    }

    private ApiException invalid() { return ApiException.invalid("阅读范围无效"); }
}
