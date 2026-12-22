package cn.tcm.platform.messaging.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.messaging.infrastructure.DirectAccounts;
import cn.tcm.platform.messaging.infrastructure.JdbcNotificationInbox;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

import java.time.*;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;
import static cn.tcm.platform.messaging.infrastructure.JdbcNotificationInbox.*;

@Service
public class InboxCommands {
    private final DirectAccounts accounts;
    private final JdbcNotificationInbox inbox;
    private final ContentSupport sql;
    private final MessageSync sync;
    private final Clock clock;
    public InboxCommands(DirectAccounts accounts,JdbcNotificationInbox inbox,ContentSupport sql,MessageSync sync,Clock clock){
        this.accounts=accounts;this.inbox=inbox;this.sql=sql;this.sync=sync;this.clock=clock;
    }

    public record Seen(Long seenVersion,Long seenCount) {}
    public record Batch(String category,String subcategory,Long snapshot) {}
    public record Acknowledge(String announcementVersionId) {}

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> acknowledge(long owner,long notice,Acknowledge input){
        accounts.active(owner,true);
        long version=id(input.announcementVersionId());
        var at=LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC);
        var row=sql.row("SELECT announcement_version_id,requires_ack+0 required_ack,withdrawn_at,"+CATEGORY+" cat "
                +VISIBLE+" AND n.id=? FOR UPDATE",owner,at,notice);
        if(!"SYSTEM".equals(row.get("cat")) || row.get("withdrawn_at")!=null
                || number(row.get("required_ack"))!=1 || !sid(version).equals(sid(row.get("announcement_version_id"))))
            throw ApiException.conflict("当前公告版本不可确认，请刷新");
        sql.db.update("""
            INSERT INTO notification_acknowledgements(notification_id,user_id,announcement_version_id,acknowledged_at)
            VALUES(?,?,?,?) ON DUPLICATE KEY UPDATE acknowledged_at=acknowledged_at
            """,notice,owner,version,at);
        sql.db.update("UPDATE user_notifications SET read_at=COALESCE(read_at,?) WHERE id=? AND user_id=?",at,notice,owner);
        return inbox.own(owner,notice,clock.instant());
    }

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public List<Map<String,Object>> urgent(long owner){
        accounts.active(owner,false);
        var now=clock.instant();
        return sql.db.queryForList("SELECT n.id "+VISIBLE+"""
             AND priority='URGENT' AND kind IN ('EMERGENCY_MAINTENANCE','MAJOR_SECURITY_RISK')
             AND withdrawn_at IS NULL AND (read_at IS NULL OR requires_ack=1)
             AND NOT EXISTS(SELECT 1 FROM notification_acknowledgements a WHERE a.notification_id=n.id)
             ORDER BY n.id DESC LIMIT 10
            """,Long.class,owner,LocalDateTime.ofInstant(now,ZoneOffset.UTC)).stream()
                .map(notice->inbox.own(owner,notice,now)).toList();
    }

    public record Hide(List<String> ids) {}

    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Map<String,Object> list(long owner,String status,int page,int size,String category,String sub){
        accounts.active(owner,false);
        long snapshot=sync.head(owner);
        var result=inbox.list(owner,status,page,size,clock.instant(),category,sub);
        return map("items",result.items(),"page",page,"pageSize",size,"total",result.total(),"snapshot",sid(snapshot));
    }

    private int confirm(long owner,long notice,long version,LocalDateTime at){
        if(version==0)return sql.db.update("""
            UPDATE user_notifications SET read_at=? WHERE id=? AND user_id=? AND event_version=0 AND read_at IS NULL
            """,at,notice,owner);
        // A later addition stays unread even if another member withdrew between display and confirmation.
        return sql.db.update("""
            UPDATE user_notifications n SET read_event_version=?,
              read_at=IF(EXISTS(SELECT 1 FROM notification_aggregate_items i JOIN sys_users u ON u.id=i.actor_id AND u.status='ACTIVE'
                WHERE i.aggregate_id=n.aggregate_id AND i.active=1 AND i.silent=0 AND i.added_version>?),NULL,?)
            WHERE id=? AND user_id=? AND aggregate_id IS NOT NULL AND read_event_version<? AND event_version>=?
            """,version,version,at,notice,owner,version,version);
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> read(long owner,long notice,Seen seen){
        accounts.active(owner,true);
        var now=clock.instant();
        if(seen==null)return inbox.read(owner,notice,now);
        var row=sql.row("SELECT n.event_version,n.aggregate_id "+VISIBLE+" AND n.id=? FOR UPDATE",owner,LocalDateTime.ofInstant(now,ZoneOffset.UTC),notice);
        if(seen.seenVersion()==null || seen.seenVersion()<0 || seen.seenVersion()>number(row.get("event_version"))
                || row.get("aggregate_id")!=null && (seen.seenCount()==null || seen.seenCount()<1 || seen.seenCount()>seen.seenVersion()))
            throw ApiException.invalid("阅读边界无效");
        confirm(owner,notice,seen.seenVersion(),LocalDateTime.ofInstant(now,ZoneOffset.UTC));
        return inbox.own(owner,notice,now);
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> readAll(long owner,Batch request){
        accounts.active(owner,true);
        if(request.snapshot()==null || request.snapshot()<0 || request.snapshot()>sync.head(owner))
            throw ApiException.invalid("通知快照无效");
        var at=LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC);
        var args=new ArrayList<Object>(List.of(request.snapshot(),owner,at,request.snapshot()));
        var rows=sql.db.queryForList("""
            SELECT n.id,COALESCE((SELECT MAX(i.added_version) FROM notification_aggregate_items i
               WHERE i.aggregate_id=n.aggregate_id AND i.added_seq<=?),0) boundary
            """+VISIBLE+"""
              AND n.read_at IS NULL AND NOT EXISTS(SELECT 1 FROM message_sync_events e
                WHERE e.user_id=n.user_id AND e.object_type='NOTIFICATION' AND e.object_id=n.id
                AND e.event_type='NOTIFICATION_NEW' AND e.user_seq>?)
            """+filter(request.category(),request.subcategory(),args)+" ORDER BY n.id FOR UPDATE",args.toArray());
        int updated=0;
        for(var row:rows)updated+=confirm(owner,number(row.get("id")),number(row.get("boundary")),at);
        return map("updatedCount",updated,"count",inbox.unread(owner,clock.instant()));
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> hide(long owner,Hide input){
        accounts.active(owner,true);
        if(input.ids()==null || input.ids().isEmpty() || input.ids().size()>100)throw ApiException.invalid("请选择 1 至 100 项");
        int updated=0;
        var ids=input.ids().stream().map(ContentSupport::id).distinct().sorted().toList();
        for(long notice:ids){
            var row=sql.row("SELECT "+CATEGORY+" cat,priority,requires_ack+0 ack FROM user_notifications WHERE user_id=? AND id=? FOR UPDATE",owner,notice);
            if(!"INTERACTION".equals(row.get("cat")) || !"NORMAL".equals(row.get("priority")) || number(row.get("ack"))!=0)
                throw ApiException.invalid("仅可隐藏普通互动通知");
        }
        for(long notice:ids){
            updated+=sql.db.update("UPDATE user_notifications SET hidden_at=UTC_TIMESTAMP(3) WHERE user_id=? AND id=? AND hidden_at IS NULL",owner,notice);
        }
        return map("updatedCount",updated,"count",inbox.unread(owner,clock.instant()));
    }
}
