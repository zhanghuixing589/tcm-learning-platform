package cn.tcm.platform.messaging.infrastructure;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.common.PageResult;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.content.application.PublishedResourceAccess;
import cn.tcm.platform.messaging.application.Interactions;
import cn.tcm.platform.messaging.application.NotificationInbox;
import cn.tcm.platform.messaging.domain.NotificationPath;
import org.springframework.stereotype.Repository;
import java.time.*;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;

@Repository
public class JdbcNotificationInbox implements NotificationInbox {
    public static final String CATEGORY="""
        COALESCE(category,CASE WHEN kind IN ('POST_COMMENT','COMMENT_REPLY') THEN 'INTERACTION'
          WHEN kind IN ('SYSTEM','ANNOUNCEMENT','SECURITY','MAINTENANCE','EMERGENCY_MAINTENANCE','MAJOR_SECURITY_RISK','ACCOUNT_STATUS','ROLE_CHANGED','ROLE_RESULT') OR LEFT(kind,7)='SYSTEM_' THEN 'SYSTEM'
          ELSE 'BUSINESS' END)
        """;
    public static final String SUB="""
        COALESCE(subcategory,CASE
          WHEN kind IN ('POST_COMMENT','COMMENT_REPLY') THEN 'COMMENTS'
          WHEN kind IN ('SECURITY','MAJOR_SECURITY_RISK','ACCOUNT_STATUS') THEN 'SECURITY'
          WHEN kind IN ('ROLE_CHANGED','ROLE_RESULT') THEN 'IDENTITY'
          WHEN kind IN ('ANNOUNCEMENT','MAINTENANCE','EMERGENCY_MAINTENANCE') THEN 'ANNOUNCEMENTS'
          WHEN kind='SYSTEM' OR LEFT(kind,7)='SYSTEM_' THEN 'PLATFORM'
          WHEN kind IN ('SCIENCE_DISPUTE','SCIENCE_REVIEW_ASSIGNED','COMMUNITY_REVIEW_REMINDER') THEN 'TASKS'
          WHEN science_resource_id IS NOT NULL OR LEFT(kind,8)='SCIENCE_' THEN 'SCIENCE'
          WHEN LEFT(kind,7)='SOURCE_' OR relative_path LIKE '/contribute/sources/%' THEN 'SOURCES'
          WHEN kind IN ('DM_GOVERNANCE','COMMUNITY_DECISION','COMMUNITY_REPORT_RESULT','COMMUNITY_WORKFLOW','REPORT_SUBMITTED') THEN 'GOVERNANCE'
          WHEN LEFT(kind,7)='CIRCLE_' OR LEFT(kind,10)='COMMUNITY_' OR LEFT(kind,8)='ARTICLE_' OR relative_path LIKE '/account/articles/%' THEN 'COMMUNITY'
          WHEN kind='REVIEW_RESULT' OR LEFT(kind,10)='KNOWLEDGE_' THEN 'KNOWLEDGE'
          ELSE kind END)
        """;
    public static final String VISIBLE="""
        FROM user_notifications n WHERE n.user_id=? AND n.hidden_at IS NULL AND (n.expires_at IS NULL OR n.expires_at>?)
        AND (n.aggregate_id IS NULL OR EXISTS(
          SELECT 1 FROM notification_aggregate_items i JOIN sys_users a ON a.id=i.actor_id AND a.status='ACTIVE'
          WHERE i.aggregate_id=n.aggregate_id AND i.active=1))
        """;
    private static final String SELECT="SELECT n.*,(SELECT v.payload->>'$.image' FROM message_ops_versions v WHERE v.id=n.announcement_version_id AND n.withdrawn_at IS NULL) notice_image,(SELECT v.payload->>'$.button' FROM message_ops_versions v WHERE v.id=n.announcement_version_id AND n.withdrawn_at IS NULL) notice_button,(SELECT a.acknowledged_at FROM notification_acknowledgements a WHERE a.notification_id=n.id) confirmed_at,"+CATEGORY+" cat,"+SUB+" sub ";
    private final ContentSupport sql;
    private final BusinessNotices business;
    public JdbcNotificationInbox(ContentSupport sql,BusinessNotices business){this.sql=sql;this.business=business;}
    private static LocalDateTime at(Instant now){return LocalDateTime.ofInstant(now,ZoneOffset.UTC);}

    public static String filter(String category,String sub,List<Object> args){
        String where="";
        if(category!=null && !category.isBlank() && !"ALL".equals(category)){
            if(!Set.of("INTERACTION","SYSTEM","BUSINESS").contains(category))throw ApiException.invalid("通知分类无效");
            where+=" AND "+CATEGORY+"=?";
            args.add(category);
        }
        if(sub!=null && !sub.isBlank()){
            if(sub.length()>40)throw ApiException.invalid("通知子类无效");
            if("COMMENTS_MENTIONS".equals(sub)){
                if(!"INTERACTION".equals(category))throw ApiException.invalid("通知分类无效");
                return where+" AND "+SUB+" IN ('COMMENTS','MENTIONS')";
            }
            where+=" AND "+SUB+"=?";
            args.add(sub);
        }
        return where;
    }

    private Map<String,Object> view(Map<String,Object> row) {
        long owner=number(row.get("user_id"));
        var result=map("id",sid(row.get("id")),"kind",row.get("kind"),"title",row.get("title"),
                "body",row.get("body"),"resourceId",sid(row.get("resource_id")),
                "relativePath",NotificationPath.safePath(row.get("relative_path")),
                "readAt",utc(row.get("read_at")),"createdAt",utc(row.get("created_at")),
                "category",row.get("cat"),"subcategory",row.get("sub"),"priority",row.get("priority"),
                "lastEventAt",utc(row.get("last_event_at")),"requiresAck",row.get("requires_ack"),
                "eventVersion",sid(row.get("event_version")),"targetState","AVAILABLE");
        if(!"INTERACTION".equals(row.get("cat"))){
            business.present(owner,row,result);
            if(row.get("notice_image")!=null)result.put("noticeImage",row.get("notice_image"));
            if(row.get("notice_button")!=null)result.put("noticeButton",row.get("notice_button"));
            return result;
        }
        if("FOLLOWS".equals(row.get("sub")) && row.get("day_count")!=null)
            result.put("dayFollowCount",row.get("day_count"));
        Object actor=row.get("interaction_actor_id"),comment=row.get("interaction_comment_id");
        if(actor!=null){
            var people=sql.db.queryForList("""
                SELECT CAST(u.id AS CHAR) id,u.nickname,IF(u.avatar_path IS NULL,NULL,CONCAT('/api/v1/users/',u.id,'/avatar')) avatarUrl,
                 EXISTS(SELECT 1 FROM user_follows WHERE follower_id=? AND followed_id=u.id) following,
                 EXISTS(SELECT 1 FROM user_follows WHERE follower_id=u.id AND followed_id=?) followsYou
                FROM sys_users u WHERE u.id=? AND u.status='ACTIVE'
                """,owner,owner,actor);
            if(people.isEmpty())return unavailable(result);
            var person=people.get(0);
            for(String k:List.of("following","followsYou"))person.put(k,number(person.get(k))>0);
            result.put("actor",person);
        }
        if(row.get("aggregate_id")!=null){
            Object group=row.get("aggregate_id");
            String members=" FROM notification_aggregate_items i JOIN sys_users u ON u.id=i.actor_id AND u.status='ACTIVE' WHERE i.aggregate_id=? AND i.active=1";
            result.put("activeCount",sql.count("SELECT COUNT(*)"+members,group));
            result.put("newCount",sql.count("SELECT COUNT(*)"+members+" AND i.silent=0 AND i.added_version>?",group,row.get("read_event_version")));
            if(!"BOOKMARK".equals(row.get("kind")))result.put("actors",sql.db.queryForList(
                "SELECT CAST(u.id AS CHAR) id,u.nickname,IF(u.avatar_path IS NULL,NULL,CONCAT('/api/v1/users/',u.id,'/avatar')) avatarUrl"
                +members+" ORDER BY i.added_version DESC LIMIT 10",group));
        }
        if(row.get("resource_id")!=null){
            long resource=number(row.get("resource_id"));
            if(!Interactions.visible(sql,resource))return unavailable(result);
            if(comment!=null){
                var current=Interactions.comment(sql,resource,number(comment));
                if(current==null)return unavailable(result);
                result.put("commentId",sid(comment));
                result.put("rootCommentId",sid(current.get("root_comment_id")));
                result.put("preview",PublishedResourceAccess.excerpt(sid(current.get("body"))));
                result.put("likes",Interactions.likes(sql,owner,number(comment),number(current.get("user_id"))));
            }else result.put("preview",sql.row("SELECT p.title FROM content_resources r JOIN content_revisions p ON p.id=r.published_revision_id WHERE r.id=?",resource).get("title"));
        }
        return result;
    }

    private Map<String,Object> unavailable(Map<String,Object> result) {
        result.put("targetState","UNAVAILABLE");
        result.put("relativePath",null);
        result.put("body","关联内容暂不可查看。");
        return result;
    }

    @Override public Map<String,Object> own(long owner,long id,Instant now) {
        return view(sql.row(SELECT+VISIBLE+" AND n.id=?",owner,at(now),id));
    }

    @Override public long unread(long owner,Instant now) {
        return sql.count("SELECT COUNT(*) "+VISIBLE+" AND read_at IS NULL",owner,at(now));
    }

    @Override public PageResult<Map<String,Object>> list(long owner,String status,int page,int size,Instant now) {
        return list(owner,status,page,size,now,null,null);
    }

    public PageResult<Map<String,Object>> list(long owner,String status,int page,int size,Instant now,String category,String sub){
        int offset=PageResult.offset(page,size);
        var args=new ArrayList<Object>(List.of(owner,at(now)));
        String source=VISIBLE+filter(category,sub,args)+switch(status){
            case "READ" -> " AND read_at IS NOT NULL";
            case "UNREAD" -> " AND read_at IS NULL";
            case "ALL" -> "";
            default -> throw ApiException.invalid("通知筛选状态无效");
        };
        long count=sql.count("SELECT COUNT(*) "+source,args.toArray());
        args.add(size);
        args.add(offset);
        // Count the filtered Shanghai day before pagination, including followers on adjacent pages.
        var rows=sql.db.queryForList(SELECT+"""
            ,COUNT(*) OVER (PARTITION BY n.subcategory,DATE(n.created_at + INTERVAL 8 HOUR)) day_count
            """+source+" ORDER BY FIELD(priority,'URGENT','IMPORTANT','NORMAL'),COALESCE(last_event_at,created_at) DESC,id DESC LIMIT ? OFFSET ?",args.toArray());
        return new PageResult<>(page,size,count,rows.stream().map(this::view).toList());
    }

    @Override public Map<String,Object> read(long owner,long id,Instant now){
        sql.db.update("""
            UPDATE user_notifications SET read_at=? WHERE user_id=? AND hidden_at IS NULL AND (expires_at IS NULL OR expires_at>?)
            AND id=? AND read_at IS NULL AND event_version=0
            """,at(now),owner,at(now),id);
        return own(owner,id,now);
    }
}
