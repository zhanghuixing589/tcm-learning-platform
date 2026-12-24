package cn.tcm.platform.messaging.application;

import cn.tcm.platform.content.ContentSupport;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.*;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;
import static cn.tcm.platform.messaging.application.MessageOperations.*;

@Component
public class AnnouncementDelivery {
    private final MessageOperations ops;
    private final ContentSupport sql;
    private final TransactionTemplate tx;
    public AnnouncementDelivery(MessageOperations ops,ContentSupport sql,TransactionTemplate tx){this.ops=ops;this.sql=sql;this.tx=tx;}

    @Scheduled(initialDelay=15000,fixedDelay=5000)
    public void run(){
        for(long version:sql.db.queryForList("""
            SELECT id FROM message_ops_versions v WHERE family='announcements' AND due<=UTC_TIMESTAMP(3)
            AND (state='SCHEDULED' OR (state='LIVE' AND (
                expires<=UTC_TIMESTAMP(3) OR payload->>'$.future'='true' OR EXISTS(
                    SELECT 1 FROM message_delivery_targets t WHERE t.version_id=v.id
                    AND (t.state='PENDING' OR (t.state='FAILED' AND t.attempts<4 AND t.retry_at<=UTC_TIMESTAMP(3)))
                )
            )))
            """,Long.class)){
            try{dispatch(version);}
            catch(org.springframework.dao.DataAccessException e){
                org.slf4j.LoggerFactory.getLogger(AnnouncementDelivery.class).warn("Announcement {} batch rolled back ({})",version,e.getClass().getSimpleName());
            }
        }
    }
    public void dispatch(long version){
        tx.executeWithoutResult(status->batch(version));
    }
    boolean allowed(Object user,String permission){
        return user!=null&&sql.has(number(user),permission)&&sql.count("SELECT COUNT(*) FROM sys_users WHERE id=? AND status='ACTIVE'",user)==1;
    }
    private void batch(long version){
        var v=sql.row("SELECT * FROM message_ops_versions WHERE id=? AND family='announcements' FOR UPDATE",version);
        var now=LocalDateTime.now(ZoneOffset.UTC);
        boolean first="SCHEDULED".equals(v.get("state"));
        if(!first&&!"LIVE".equals(v.get("state"))||Instant.parse(utc(v.get("due"))).isAfter(now.toInstant(ZoneOffset.UTC)))return;
        var p=ops.parse(v.get("payload"));
        boolean expired=time(p,"expires")!=null&&!time(p,"expires").isAfter(now);
        if(expired||!allowed(v.get("author"),MANAGE)||!allowed(v.get("publisher"),PUBLISH)
            ||needsReview(p)&&!allowed(v.get("reviewer"),REVIEW)){
            sql.db.update("UPDATE message_ops_versions SET state=?,revision=revision+1 WHERE id=?",expired?"EXPIRED":first?"BLOCKED":"STOPPED",version);
            sql.db.update("UPDATE message_delivery_targets SET state='CANCELLED',error_code=? WHERE version_id=? AND state IN ('FAILED','PENDING')",expired?"EXPIRED":"PERMISSION",version);
            return;
        }
        String scope=p.get("scope").asText(), target=p.path("targets").asText();
        String predicate=switch(scope){
            case "ROLE" -> "EXISTS(SELECT 1 FROM sys_user_roles r WHERE r.user_id=u.id AND r.role_id=?)";
            case "CIRCLE" -> "EXISTS(SELECT 1 FROM community_circle_members m WHERE m.user_id=u.id AND m.circle_id=? AND m.state='JOINED')";
            case "USERS" -> "FIND_IN_SET(u.id,?)>0";
            default -> "?=''";
        };
        if(first||p.path("future").asBoolean()){
            long batch=sql.count("SELECT COALESCE(MAX(batch_no),0)+1 FROM message_delivery_targets WHERE version_id=?",version);
            sql.db.update("""
                INSERT INTO message_delivery_targets(version_id,recipient,batch_no)
                SELECT ?,u.id,?+FLOOR((ROW_NUMBER() OVER(ORDER BY u.id)-1)/100) FROM sys_users u
                LEFT JOIN message_delivery_targets t ON t.version_id=? AND t.recipient=u.id WHERE t.recipient IS NULL AND
                """+predicate,version,batch,version,target);
            if(first)sql.db.update("UPDATE message_ops_versions SET state='LIVE',published=?,revision=revision+1 WHERE id=?",now,version);
        }
        for(long user:sql.db.queryForList("""
            SELECT recipient FROM message_delivery_targets WHERE version_id=? AND
            (state='PENDING' OR (state='FAILED' AND attempts<4 AND retry_at<=?))
            ORDER BY batch_no,recipient LIMIT 100
            """,Long.class,version,now)){
            if(sql.count("SELECT COUNT(*) FROM sys_users u WHERE id=? AND status='ACTIVE' AND "+predicate+" FOR UPDATE",user,target)==0){
                sql.db.update("UPDATE message_delivery_targets SET state='EXCLUDED',error_code='INELIGIBLE' WHERE version_id=? AND recipient=?",version,user);
                continue;
            }
            try{
                sql.db.update("""
                    INSERT INTO user_notifications(user_id,event_key,kind,title,body,priority,requires_ack,announcement_version_id,
                        correction_of_version_id,expires_at,relative_path) VALUES(?,?,?,?,?,?,?,?,?,?,?)
                    """,user,"announcement:"+version+":"+user,p.get("kind").asText(),p.get("title").asText(),p.get("body").asText(),
                    p.get("priority").asText(),p.path("ack").asBoolean(),version,v.get("correction"),v.get("expires"),text(p.path("path").asText().isBlank()?null:p.path("path").asText(),512,false));
            }catch(org.springframework.dao.DataAccessException failure){
                if(sql.count("SELECT COUNT(*) FROM user_notifications WHERE user_id=? AND announcement_version_id=?",user,version)==0){
                    sql.db.update("""
                        UPDATE message_delivery_targets SET state='FAILED',attempts=attempts+1,retry_at=?,error_code='INBOX_WRITE'
                        WHERE version_id=? AND recipient=?
                        """,now.plusMinutes(1),version,user);
                    continue;
                }
            }
            sql.db.update("""
                UPDATE message_delivery_targets SET state='SUCCESS',attempts=attempts+1,delivered=?,error_code=NULL,retry_at=NULL
                WHERE version_id=? AND recipient=?
                """,now,version,user);
        }
    }
}
