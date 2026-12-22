package cn.tcm.platform.messaging.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.community.application.CommunitySourceHash;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.content.application.PublishedResourceAccess;
import cn.tcm.platform.messaging.infrastructure.InteractionEvents;
import java.util.*;

import static cn.tcm.platform.content.ContentSupport.*;

/** Offsets use Java/DOM UTF-16 indices into the LF-normalized source, end exclusive. */
public final class Mentions {
    private Mentions() {}
    public record Mark(String userId,int start,int end) {}

    public static String hash(String original,List<Mark> marks) {
        return marks==null || marks.isEmpty()?original:CommunitySourceHash.canonical(map("content",original,"mentions",marks));
    }

    private static final String ELIGIBLE="""
        FROM sys_users u LEFT JOIN user_message_settings s ON s.user_id=u.id
        LEFT JOIN user_follows mine ON mine.follower_id=? AND mine.followed_id=u.id
        LEFT JOIN user_follows theirs ON theirs.follower_id=u.id AND theirs.followed_id=?
        WHERE u.status='ACTIVE' AND u.id<>? AND NOT EXISTS(
            SELECT 1 FROM user_blocks b WHERE b.active_slot=1 AND
            ((b.blocker_id=? AND b.blocked_id=u.id) OR (b.blocker_id=u.id AND b.blocked_id=?)))
          AND (COALESCE(s.mention_scope,'EVERYONE')='EVERYONE' OR
               (theirs.id IS NOT NULL AND (s.mention_scope='FOLLOWING' OR (s.mention_scope='MUTUAL' AND mine.id IS NOT NULL))))
        """;

    public static List<Map<String,Object>> candidates(ContentSupport sql,long actor,String q) {
        if(q.length()>80)throw ApiException.invalid("搜索内容过长");
        return sql.db.queryForList("SELECT CAST(u.id AS CHAR) id,u.nickname,"+
                "IF(u.avatar_path IS NULL,NULL,CONCAT('/api/v1/users/',u.id,'/avatar')) avatarUrl "+ELIGIBLE+"""
            AND LOCATE(?,u.nickname)>0 ORDER BY (mine.id IS NOT NULL AND theirs.id IS NOT NULL) DESC,
            (mine.id IS NOT NULL) DESC,u.nickname,u.id LIMIT 20
            """,actor,actor,actor,actor,actor,q.strip());
    }

    public static void save(ContentSupport sql,long actor,String type,long target,long rev,String body,List<Mark> marks) {
        sql.db.update("DELETE FROM content_mention_revisions WHERE target_type=? AND revision_id=?",type,rev);
        if(marks==null || marks.isEmpty())return;
        var users=new TreeMap<Long,List<Mark>>();
        int previous=-1;
        for(Mark mark:marks) {
            if(mark==null || mark.start()<previous || mark.start()<0 || mark.end()>body.length() || mark.end()<=mark.start())
                throw ApiException.invalid("提及位置无效，请重新选择用户");
            users.computeIfAbsent(id(mark.userId()),k->new ArrayList<>()).add(mark);
            previous=mark.end();
        }
        int max=type.equals("COMMENT")?5:10;
        if(users.size()>max)throw ApiException.invalid("最多提及 "+max+" 人");
        users.forEach((user,positions)->{
            var names=sql.db.queryForList("SELECT u.nickname "+ELIGIBLE+" AND u.id=?",String.class,actor,actor,actor,actor,actor,user);
            if(names.isEmpty())throw new ApiException(403,"MENTION_UNAVAILABLE","当前无法提及该用户");
            for(var position:positions)
                if(!body.substring(position.start(),position.end()).equals("@"+names.get(0)))
                    throw ApiException.invalid("提及与正文不符，请重新选择用户");
            sql.db.update("""
                INSERT INTO content_mention_revisions(target_type,target_id,revision_id,mentioned_user_id,offsets)
                VALUES(?,?,?,?,?)
                """,type,target,rev,user,CommunitySourceHash.json(positions));
        });
    }

    public static void publish(ContentSupport sql,long resource,Long comment,long rev) {
        String type;
        long actor,primary=0,target=comment==null?resource:comment;
        if(comment==null){
            var r=sql.row("SELECT owner_id,resource_type FROM content_resources WHERE id=? AND published_revision_id=?",resource,rev);
            actor=number(r.get("owner_id"));
            type=sid(r.get("resource_type"));
        }else{
            var r=sql.row("""
                SELECT c.user_id,COALESCE(p.user_id,r.owner_id) recipient FROM community_comments c
                JOIN content_resources r ON r.id=c.resource_id LEFT JOIN community_comments p ON p.id=c.parent_comment_id
                WHERE c.id=? AND c.resource_id=? AND c.published_revision_id=?
                """,comment,resource,rev);
            actor=number(r.get("user_id"));
            primary=number(r.get("recipient"));
            type="COMMENT";
        }
        sql.db.update("UPDATE content_mentions SET active=0 WHERE target_type=? AND target_id=?",type,target);
        var rows=sql.db.queryForList("""
            SELECT mentioned_user_id,offsets FROM content_mention_revisions
            WHERE target_type=? AND target_id=? AND revision_id=? ORDER BY mentioned_user_id
            """,type,target,rev);
        if(rows.isEmpty())return;
        if(sql.count("SELECT COUNT(*) "+PublishedResourceAccess.JOINS+" WHERE r.id=? AND "+PublishedResourceAccess.AVAILABLE,resource)==0
                || comment!=null && Interactions.comment(sql,resource,comment)==null)return;
        for(var row:rows){
            long user=number(row.get("mentioned_user_id"));
            sql.db.queryForList("SELECT id FROM sys_users WHERE id=? FOR SHARE",user);
            if(sql.count("SELECT COUNT(*) "+ELIGIBLE+" AND u.id=?",actor,actor,actor,actor,actor,user)==0)continue;
            sql.db.update("""
                INSERT INTO content_mentions(target_type,target_id,mentioned_user_id,revision_id,offsets,active)
                VALUES(?,?,?,?,?,1) ON DUPLICATE KEY UPDATE active=1,revision_id=?,offsets=?
                """,type,target,user,rev,row.get("offsets"),rev,row.get("offsets"));
            int first=sql.db.update("""
                UPDATE content_mentions SET notified_at=UTC_TIMESTAMP(3) WHERE target_type=? AND target_id=?
                AND mentioned_user_id=? AND notified_at IS NULL
                """,type,target,user);
            if(first==0 || user==primary || !InteractionEvents.enabled(sql,user,"MENTIONS") || !InteractionEvents.allowed(sql,actor,user,resource))continue;
            String key="mention:"+type+":"+target;
            sql.db.update("""
                INSERT INTO notification_events(event_key,recipient_id,actor_id,kind,target_type,target_id,occurred_at)
                VALUES(?,?,?,'MENTION',?,?,UTC_TIMESTAMP(3))
                """,key,user,actor,type,target);
            sql.db.update("""
                INSERT INTO user_notifications(user_id,event_key,kind,title,body,resource_id,relative_path,
                  interaction_actor_id,interaction_comment_id,category,subcategory)
                VALUES(?,?,'MENTION','有人提到了你','打开原文查看提及。',?,?,?,?,'INTERACTION','MENTIONS')
                """,user,key,resource,"/resources/"+resource+(comment==null?"":"?comment="+comment),actor,comment);
        }
    }
}
