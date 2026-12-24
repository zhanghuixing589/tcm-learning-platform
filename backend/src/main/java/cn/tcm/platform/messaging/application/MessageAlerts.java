package cn.tcm.platform.messaging.application;

import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.messaging.infrastructure.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static cn.tcm.platform.content.ContentSupport.*;
import static cn.tcm.platform.messaging.infrastructure.JdbcNotificationInbox.*;

@Service
@Transactional(readOnly=true)
public class MessageAlerts {
    private final ContentSupport sql;
    private final DirectAccounts accounts;
    public MessageAlerts(ContentSupport sql,DirectAccounts accounts){ this.sql=sql; this.accounts=accounts; }

    // The sync channel carries identifiers only. Resolve a hint under the viewer's current access.
    public Map<String,Object> hint(long actor,long event){
        accounts.active(actor,false);
        var e=sql.row("SELECT event_type,object_id FROM message_sync_events WHERE user_id=? AND id=?",actor,event);
        var o=(MessagePreferences.Options)MessagePreferences.current(sql,actor).get("options");
        long id=number(e.get("object_id"));
        String type=e.get("event_type").toString();
        if(type.equals("DM_NEW") || type.equals("DM_REQUEST_NEW")){
            boolean request=type.equals("DM_REQUEST_NEW");
            if(request && !o.requestAlert())return Map.of();
            if(sql.count("""
                SELECT COUNT(*) FROM message_sync_events WHERE user_id=? AND object_id=? AND id>?
                 AND event_type IN ('DM_NEW','DM_REQUEST_NEW')
                """,actor,id,event)>0)return Map.of();
            var hints=sql.db.queryForList("""
                SELECT (SELECT nickname FROM sys_users WHERE id=m.sender_id) nickname,IF(? AND m.message_type='TEXT',LEFT(m.content_text,70),NULL) preview
                """+UnreadService.INCOMING+"""
                AND EXISTS(SELECT 1 FROM sys_users WHERE id=m.sender_id AND status='ACTIVE')
                AND c.id=? AND m.id=c.last_message_id AND p.mute_forever=0
                AND (p.muted_until IS NULL OR p.muted_until<=UTC_TIMESTAMP(3))
                AND m.seq_no>p.last_read_seq AND NOT EXISTS(
                   SELECT 1 FROM JSON_TABLE(p.read_ranges,'$[*]' COLUMNS(
                   lo BIGINT PATH '$[0]', hi BIGINT PATH '$[1]')) span WHERE m.seq_no BETWEEN span.lo AND span.hi)
                """+(request?" AND r.status='PENDING'":UnreadService.CHAT),o.previewEnabled(),actor,id);
            if(hints.isEmpty())return Map.of();
            var hint=hints.get(0);
            return map("title",hint.get("nickname"),"body",Objects.toString(hint.get("preview"),
                request?"发来一条消息请求":"发来一条新消息"));
        }
        if(!type.startsWith("NOTIFICATION_"))return Map.of();
        var rows=sql.db.queryForList("SELECT kind,priority,"+SUB+" sub "+VISIBLE+
            " AND n.id=? AND n.read_at IS NULL AND n.withdrawn_at IS NULL",actor,LocalDateTime.now(ZoneOffset.UTC),id);
        if(rows.isEmpty())return Map.of();
        var row=rows.get(0);
        String sub=row.get("sub").toString(),kind=row.get("kind").toString();
        if("NORMAL".equals(row.get("priority"))){
            if(sub.equals("ANNOUNCEMENTS") && !o.announcementsEnabled()
                    || sub.equals("TASKS") && !o.tasksEnabled()
                    || (kind.startsWith("CIRCLE_") || sub.equals("CIRCLES")) && !o.circlesEnabled()
                    || !InteractionEvents.enabled(sql,actor,sub))return Map.of();
        }
        return map("title","消息中心","body","你有一条新通知",
            "urgent","URGENT".equals(row.get("priority")) && sub.equals("SECURITY"));
    }
}
