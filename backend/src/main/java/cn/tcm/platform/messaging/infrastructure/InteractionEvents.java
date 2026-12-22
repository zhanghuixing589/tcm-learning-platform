package cn.tcm.platform.messaging.infrastructure;

import cn.tcm.platform.content.ContentSupport;
import java.time.LocalDateTime;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.number;

/** Called inside the interaction writer's transaction, after locking the accounts and target. */
public final class InteractionEvents {
    private InteractionEvents() {}

    public static boolean enabled(ContentSupport sql,long owner,String kind) {
        return sql.count("""
            SELECT COUNT(*) FROM user_message_settings WHERE user_id=?
              AND JSON_CONTAINS(interaction_disabled,JSON_QUOTE(?))=1
            """,owner,kind)==0;
    }

    public static boolean allowed(ContentSupport sql,long actor,long owner,Long resource) {
        return actor!=owner && !BlockRelations.blocked(sql.db,actor,owner)
                && sql.count("SELECT COUNT(*) FROM sys_users WHERE id IN (?,?) AND status='ACTIVE'",actor,owner)==2
                && (resource==null || sql.count("SELECT COUNT(*) FROM notification_mutes WHERE user_id=? AND target_id=? AND released_at IS NULL",owner,resource)==0);
    }

    public static void follow(ContentSupport sql,long actor,long owner) {
        if (!enabled(sql,owner,"FOLLOWS") || !allowed(sql,actor,owner,null) || sql.count("""
                SELECT COUNT(*) FROM notification_events WHERE recipient_id=? AND actor_id=?
                AND kind='FOLLOW' AND occurred_at>UTC_TIMESTAMP(3)-INTERVAL 24 HOUR
                """,owner,actor)>0) return;
        String key="follow:"+UUID.randomUUID();
        sql.db.update("""
                INSERT INTO notification_events(event_key,recipient_id,actor_id,kind,target_type,target_id,occurred_at)
                VALUES(?,?,?,'FOLLOW','USER',?,UTC_TIMESTAMP(3))
                """,key,owner,actor,actor);
        sql.db.update("""
                INSERT INTO user_notifications(user_id,event_key,kind,title,body,relative_path,category,subcategory,interaction_actor_id)
                VALUES(?,?,'FOLLOW','新增关注','有人关注了你。',?,'INTERACTION','FOLLOWS',?)
                """,owner,key,"/users/"+actor,actor);
    }

    public static void reaction(ContentSupport sql,long actor,long owner,long resource,Long comment,String kind,boolean add) {
        if (actor==owner) return;
        String type=comment==null?"RESOURCE":"COMMENT";
        long target=comment==null?resource:comment;
        if (!add) {
            var ids=sql.db.queryForList("""
                SELECT a.id FROM notification_aggregates a JOIN notification_aggregate_items i ON i.aggregate_id=a.id
                WHERE a.recipient_id=? AND a.kind=? AND a.target_id=? AND i.actor_id=? AND i.active=1 ORDER BY a.id
                """,Long.class,owner,kind,target,actor);
            for(long id:ids) remove(sql,id,actor);
            return;
        }
        if (!enabled(sql,owner,kind.equals("BOOKMARK")?"BOOKMARKS":"LIKES") || !allowed(sql,actor,owner,resource)) return;
        LocalDateTime now=sql.db.queryForObject("SELECT UTC_TIMESTAMP(3)",LocalDateTime.class);
        var day=Objects.requireNonNull(now).plusHours(8).toLocalDate();
        sql.db.update("""
            INSERT INTO notification_aggregates(recipient_id,kind,target_type,target_id,day_key,last_event_at)
            VALUES(?,?,?,?,?,?) ON DUPLICATE KEY UPDATE id=id
            """,owner,kind,type,target,day,now);
        var group=sql.row("""
            SELECT id,event_version FROM notification_aggregates
            WHERE recipient_id=? AND kind=? AND target_type=? AND target_id=? AND day_key=? FOR UPDATE
            """,owner,kind,type,target,day);
        long id=number(group.get("id")),version=number(group.get("event_version"))+1;
        String key="reaction:"+id;
        if(sql.count("SELECT COUNT(*) FROM notification_aggregate_items WHERE aggregate_id=? AND actor_id=?",id,actor)>0){
            // Restoring the same person is not a new alert.
            if(sql.db.update("""
                UPDATE notification_aggregate_items SET active=1,silent=1,removed_version=NULL
                WHERE aggregate_id=? AND actor_id=? AND active=0
                """,id,actor)==1){
                sql.db.update("UPDATE notification_aggregates SET active_count=active_count+1,event_version=? WHERE id=?",version,id);
                sql.db.update("UPDATE user_notifications SET event_version=? WHERE aggregate_id=?",version,id);
            }
            return;
        }
        long event=sql.insert("""
            INSERT INTO notification_events(event_key,recipient_id,actor_id,kind,target_type,target_id,occurred_at)
            VALUES(?,?,?,?,?,?,?)
            """,key+":"+actor,owner,actor,kind,type,target,now);
        sql.db.update("UPDATE notification_aggregates SET active_count=active_count+1,event_version=?,last_event_at=? WHERE id=?",version,now,id);
        String title=switch(kind){
            case "BOOKMARK" -> "有人收藏了你的作品";
            case "COMMENT_LIKE" -> "有人赞了你的评论";
            default -> "有人赞了你的作品";
        };
        sql.db.update("""
            INSERT INTO user_notifications(user_id,event_key,kind,title,body,relative_path,resource_id,interaction_comment_id,
              category,subcategory,aggregate_id,last_event_at,event_version)
            VALUES(?,?,?,?,'查看相关内容。',?,?,?,'INTERACTION','REACTIONS',?,?,?)
            ON DUPLICATE KEY UPDATE last_event_at=?,event_version=?,read_at=NULL
            """,owner,key,kind,title,"/resources/"+resource+(comment==null?"":"?comment="+comment),resource,comment,id,now,version,now,version);
        // V42 advances this recipient's sequence in the same transaction as the notification.
        sql.db.update("""
            INSERT INTO notification_aggregate_items(aggregate_id,actor_id,event_id,active,added_version,added_seq)
            SELECT ?,?,?,1,?,sync_head FROM user_message_settings WHERE user_id=?
            """,id,actor,event,version,owner);
    }

    private static void remove(ContentSupport sql,long id,long actor) {
        long version=number(sql.row("SELECT event_version FROM notification_aggregates WHERE id=? FOR UPDATE",id).get("event_version"))+1;
        if(sql.db.update("""
            UPDATE notification_aggregate_items SET active=0,removed_version=?
            WHERE aggregate_id=? AND actor_id=? AND active=1
            """,version,id,actor)==0)return;
        sql.db.update("UPDATE notification_aggregates SET active_count=active_count-1,event_version=? WHERE id=?",version,id);
        sql.db.update("""
            UPDATE user_notifications n SET event_version=?,read_at=CASE WHEN NOT EXISTS(
              SELECT 1 FROM notification_aggregate_items i WHERE i.aggregate_id=n.aggregate_id
              AND i.active=1 AND i.silent=0 AND i.added_version>n.read_event_version)
              THEN COALESCE(read_at,UTC_TIMESTAMP(3)) ELSE read_at END WHERE aggregate_id=?
            """,version,id);
    }

    public static void block(ContentSupport sql,long a,long b) {
        sql.db.update("""
            UPDATE user_notifications SET hidden_at=UTC_TIMESTAMP(3)
            WHERE hidden_at IS NULL AND category='INTERACTION' AND
            ((user_id=? AND interaction_actor_id=?) OR (user_id=? AND interaction_actor_id=?))
            """,a,b,b,a);
        for(var row:sql.db.queryForList("""
            SELECT i.aggregate_id,i.actor_id FROM notification_aggregate_items i
            JOIN notification_aggregates g ON g.id=i.aggregate_id WHERE i.active=1
              AND ((g.recipient_id=? AND i.actor_id=?) OR (g.recipient_id=? AND i.actor_id=?))
            ORDER BY i.aggregate_id
            """,a,b,b,a)) remove(sql,number(row.get("aggregate_id")),number(row.get("actor_id")));
    }
}
