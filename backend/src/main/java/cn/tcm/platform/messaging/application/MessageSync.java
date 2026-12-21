package cn.tcm.platform.messaging.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;

@Service
public class MessageSync {
    private final ContentSupport sql;
    public MessageSync(ContentSupport sql) { this.sql=sql; }

    @Transactional(propagation=Propagation.MANDATORY)
    public void emit(long user, String type, Long thread) {
        sql.db.update("""
            INSERT INTO user_message_settings(user_id,sync_head) VALUES(?,1)
            ON DUPLICATE KEY UPDATE sync_head=sync_head+1
            """,user);
        sql.db.update("""
            INSERT INTO message_sync_events(user_id,user_seq,event_type,object_type,object_id,object_version)
            SELECT user_id,sync_head,?,?,?,sync_head FROM user_message_settings WHERE user_id=?
            """,type,thread==null?"ACCOUNT":"CONVERSATION",thread==null?user:thread,user);
    }

    public long head(long user) {
        return sql.count("SELECT COALESCE(MAX(sync_head),0) FROM user_message_settings WHERE user_id=?",user);
    }

    private ApiException expired() { return new ApiException(410,"SYNC_EXPIRED","请刷新消息快照"); }

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Map<String,Object> pull(long user,long cursor,int limit) {
        if(cursor<0 || limit<1 || limit>100) throw ApiException.invalid("同步参数无效");
        long upper=head(user);
        if(cursor>upper) throw expired();
        var events=sql.db.query("""
            SELECT * FROM message_sync_events WHERE user_id=? AND user_seq>? AND user_seq<=?
            ORDER BY user_seq LIMIT ?
            """,(rs,i)->map("eventId",rs.getString("id"),"userSeq",rs.getString("user_seq"),
                    "type",rs.getString("event_type"),"objectType",rs.getString("object_type"),
                    "objectId",rs.getString("object_id"),"version",rs.getString("object_version"),
                    "occurredAt",utc(rs.getTimestamp("occurred_at"))),user,cursor,upper,limit);
        for(var event:events) if(++cursor!=id((String)event.get("userSeq"))) throw expired();
        if(events.size()<limit && cursor!=upper) throw expired();
        return map("events",events,"nextCursor",sid(cursor),"hasMore",cursor<upper,"snapshotVersion",sid(upper));
    }
}
