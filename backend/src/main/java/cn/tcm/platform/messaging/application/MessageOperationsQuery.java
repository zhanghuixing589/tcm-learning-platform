package cn.tcm.platform.messaging.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.messaging.infrastructure.MessageSockets;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;
import static cn.tcm.platform.messaging.application.MessageOperations.*;

@Service
public class MessageOperationsQuery {
    private final MessageOperations ops;
    private final ContentSupport sql;
    private final ObjectProvider<MessageSockets> sockets;
    public MessageOperationsQuery(MessageOperations ops,ContentSupport sql,ObjectProvider<MessageSockets> sockets){
        this.ops=ops;this.sql=sql;this.sockets=sockets;
    }
    public Object query(long actor,String family,Long key,String action,int page,int days){
        ops.active(actor);
        valid(page>0&&page<=100000);
        int offset=(page-1)*25;
        if(action!=null){
            valid(family.equals("message-deliveries")&&key!=null);
            sql.require(actor,DELIVERY);
            if(action.equals("unconfirmed")){
                sql.require(actor,PUBLISH);
                check(sql.count("""
                    SELECT COUNT(*) FROM message_ops_versions WHERE id=? AND family='announcements' AND state='LIVE'
                    AND (expires IS NULL OR expires>UTC_TIMESTAMP(3)) AND payload->>'$.ack'='true'
                    AND payload->>'$.priority' IN ('IMPORTANT','URGENT')
                    """,key)==1);
                return sql.db.queryForList("""
                    SELECT CAST(n.user_id AS CHAR) recipient FROM user_notifications n
                    LEFT JOIN notification_acknowledgements a ON a.notification_id=n.id
                    WHERE n.announcement_version_id=? AND n.requires_ack=1 AND a.notification_id IS NULL ORDER BY n.user_id LIMIT 25 OFFSET ?
                    """,key,offset);
            }
            valid(action.equals("failures"));
            return sql.db.queryForList("""
                SELECT batch_no,attempts,error_code,COUNT(*) amount FROM message_delivery_targets
                WHERE version_id=? AND state IN ('FAILED','EXCLUDED','CANCELLED')
                GROUP BY batch_no,attempts,error_code ORDER BY batch_no,attempts,error_code LIMIT 25 OFFSET ?
                """,key,offset);
        }
        switch(family){
            case "message-statistics" -> {
                sql.require(actor,"message:statistics:read");
                valid(Set.of(1,7,30).contains(days));
                var start=sql.row("SELECT DATE(UTC_TIMESTAMP()+INTERVAL 8 HOUR)-INTERVAL 8 HOUR-INTERVAL ? DAY since_at",days-1).get("since_at");
                var data=sql.row("""
                    SELECT UTC_TIMESTAMP(3) measured,
                    (SELECT COUNT(*) FROM dm_messages WHERE created_at>=?) messages,
                    (SELECT COUNT(DISTINCT conversation_id) FROM dm_messages WHERE created_at>=?) chats,
                    (SELECT COUNT(*) FROM dm_governance_cases WHERE created_at>=?) reports,
                    (SELECT COUNT(*) FROM dm_governance_cases WHERE created_at>=? AND risk_level<>'NORMAL') risks,
                    (SELECT COUNT(*) FROM dm_appeals WHERE submitted_at>=?) appeals,
                    (SELECT COUNT(*) FROM message_delivery_targets WHERE delivered>=?) success,
                    (SELECT COUNT(*) FROM message_delivery_targets WHERE state='FAILED' AND created>=?) failed,
                    (SELECT COUNT(*) FROM message_delivery_targets WHERE state='PENDING') pending,
                    (SELECT MIN(created) FROM message_delivery_targets WHERE state='PENDING') oldest,
                    (SELECT AVG(TIMESTAMPDIFF(MICROSECOND,created,delivered)/1000) FROM message_delivery_targets WHERE delivered>=?) delayMs,
                    (SELECT SUM(GREATEST(attempts-1,0)) FROM message_delivery_targets WHERE created>=?) retries
                    """,start,start,start,start,start,start,start,start,start);
                var socket=sockets.getIfAvailable();
                data.put("connections",socket==null?null:socket.connectionCount());
                data.put("trend",sql.db.queryForList("""
                    SELECT DATE(created_at+INTERVAL 8 HOUR) dayKey,message_type kind,COUNT(*) amount
                    FROM dm_messages WHERE created_at>=? GROUP BY dayKey,message_type ORDER BY dayKey DESC
                    """,start));
                return data;
            }
            case "message-audits" -> {
                sql.require(actor,"message:audit:read");
                return sql.db.queryForList("""
                    SELECT CAST(actor AS CHAR) actor,action,CAST(version_id AS CHAR) versionId,result,created
                    FROM message_ops_audit ORDER BY id DESC LIMIT 25 OFFSET ?
                    """,offset);
            }
            case "message-deliveries" -> {
                sql.require(actor,DELIVERY);
                return sql.db.queryForList("""
                    SELECT CAST(v.id AS CHAR) id,v.revision lockVersion,v.state,v.payload->>'$.title' title,
                    v.payload->>'$.ack' ack,UTC_TIMESTAMP(3) measured,COUNT(t.recipient) total,
                    COUNT(IF(t.state='SUCCESS',1,NULL)) success,COUNT(IF(t.state='FAILED',1,NULL)) failed,
                    COUNT(IF(t.state='PENDING',1,NULL)) pending,COUNT(IF(t.state='EXCLUDED',1,NULL)) excluded,
                    COUNT(IF(t.state='CANCELLED',1,NULL)) cancelled,COUNT(n.read_at) seen,COUNT(a.notification_id) confirmed,
                    COUNT(DISTINCT t.batch_no) batches
                    FROM message_ops_versions v LEFT JOIN message_delivery_targets t ON v.id=t.version_id
                    LEFT JOIN user_notifications n ON n.announcement_version_id=t.version_id AND n.user_id=t.recipient
                    LEFT JOIN notification_acknowledgements a ON a.notification_id=n.id
                    WHERE v.family='announcements' AND v.published IS NOT NULL AND (? IS NULL OR v.id=?)
                    GROUP BY v.id ORDER BY v.id DESC LIMIT 25 OFFSET ?
                    """,key,key,offset);
            }
            case TEMPLATE -> sql.require(actor,EDIT);
            case RULE -> sql.require(actor,POLICY);
            case NOTICE -> {
                if(!sql.has(actor,REVIEW)&&!sql.has(actor,PUBLISH))sql.require(actor,MANAGE);
            }
            default -> throw ApiException.missing();
        }
        var list=sql.db.queryForList("""
            SELECT CAST(v.id AS CHAR) id,v.revision lockVersion,v.author=? mine,v.state,v.payload,v.due,v.expires,
            CAST(v.previous_id AS CHAR) previousId,CAST(v.correction AS CHAR) correction,
            (SELECT reason FROM message_ops_audit WHERE version_id=v.id ORDER BY id DESC LIMIT 1) reason
            FROM message_ops_versions v WHERE family=? AND (? IS NULL OR v.id=?) ORDER BY v.id DESC LIMIT 25 OFFSET ?
            """,actor,family,key,key,offset);
        for(var row:list)row.put("payload",ops.parse(row.get("payload")));
        if(family.equals(RULE)){
            var current=new TreeMap<String,Integer>();
            LIMITS.keySet().forEach(k->current.put(k,limit(sql,k)));
            return map("items",list,"current",current,"limits",LIMITS);
        }
        return list;
    }
}
