package cn.tcm.platform.messaging.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.community.application.CommunitySourceHash;
import cn.tcm.platform.community.infrastructure.CommunityVisibility;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.content.application.PublishedResourceAccess;
import cn.tcm.platform.messaging.infrastructure.BlockRelations;
import cn.tcm.platform.messaging.infrastructure.DirectAccounts;
import cn.tcm.platform.messaging.infrastructure.InteractionEvents;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;

@Service
@Transactional(readOnly=true)
public class Interactions {
    private final ContentSupport sql;
    private final DirectAccounts accounts;
    private final MessageSync sync;
    public Interactions(ContentSupport sql,DirectAccounts accounts,MessageSync sync){this.sync=sync;this.sql=sql;this.accounts=accounts;}

    public static Map<String,Object> comment(ContentSupport sql,long resource,long id) {
        var rows=sql.db.queryForList("""
            SELECT c.id,c.root_comment_id,c.user_id,v.body FROM community_comments c
            JOIN community_comment_revisions v ON v.comment_id=c.id AND v.id=c.published_revision_id
            JOIN sys_users u ON u.id=c.user_id AND u.status='ACTIVE'
            WHERE c.id=? AND c.resource_id=? AND c.public_floor=1 AND c.status='VISIBLE'
              AND v.revision_state='APPROVED' AND
            """+CommunityVisibility.commentAllowed("c","v"),id,resource);
        return rows.isEmpty()?null:rows.get(0);
    }

    public static boolean visible(ContentSupport sql,long resource){
        return sql.count("SELECT COUNT(*) "+PublishedResourceAccess.JOINS+
                " JOIN community_post_profiles cp ON cp.resource_id=r.id WHERE r.id=? AND r.resource_type IN ('POST','ARTICLE') AND "
                +PublishedResourceAccess.AVAILABLE,resource)==1;
    }

    public static Map<String,Object> likes(ContentSupport sql,long user,long comment,long author){
        return map("count",sql.count("""
            SELECT COUNT(*) FROM community_comment_likes k JOIN sys_users u ON u.id=k.user_id AND u.status='ACTIVE'
            WHERE k.comment_id=?
            """,comment),"liked",sql.count("SELECT COUNT(*) FROM community_comment_likes WHERE user_id=? AND comment_id=?",user,comment)>0,
            "canLike",user!=author && !BlockRelations.blocked(sql.db,user,author));
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> like(long actor,long id,boolean add) {
        var row=sql.row("SELECT user_id,resource_id FROM community_comments WHERE id=?",id);
        long author=number(row.get("user_id")),resource=number(row.get("resource_id"));
        if(author==actor)throw ApiException.invalid("不能给自己的评论点赞");
        accounts.lock(actor,author);
        BlockRelations.requireInteraction(sql.db,actor,author);
        sql.row("SELECT id FROM content_resources WHERE id=? FOR UPDATE",resource);
        sql.row("SELECT id FROM community_comments WHERE id=? FOR UPDATE",id);
        if(!visible(sql,resource) || comment(sql,resource,id)==null)throw ApiException.missing();
        boolean current=sql.count("SELECT COUNT(*) FROM community_comment_likes WHERE comment_id=? AND user_id=?",id,actor)>0;
        if(current!=add){
            sql.db.update(add?"INSERT INTO community_comment_likes(comment_id,user_id) VALUES(?,?)":
                    "DELETE FROM community_comment_likes WHERE comment_id=? AND user_id=?",id,actor);
            InteractionEvents.reaction(sql,actor,author,resource,id,"COMMENT_LIKE",add);
        }
        return likes(sql,actor,id,author);
    }

    public List<Map<String,Object>> candidates(long actor,String q) {
        accounts.active(actor,false);
        return Mentions.candidates(sql,actor,q);
    }

    public List<String> draft(long actor,String type,long revision){
        accounts.active(actor,false);
        String target=type.equals("COMMENT")?
                "SELECT c.id FROM community_comments c JOIN community_comment_revisions v ON v.comment_id=c.id WHERE v.id=? AND c.user_id=?":
                "SELECT r.id FROM content_resources r JOIN content_revisions v ON v.resource_id=r.id WHERE v.id=? AND r.owner_id=?";
        long id=number(sql.row(target,revision,actor).get("id"));
        return sql.db.queryForList("""
            SELECT offsets FROM content_mention_revisions WHERE target_type=? AND target_id=? AND revision_id=?
            """,String.class,type,id,revision);
    }

    public record Preferences(DirectMessageTypes.Scope mentionScope,Set<String> disabled,Long lockVersion) {}
    private static final Set<String> CHANNELS=Set.of("COMMENTS","LIKES","BOOKMARKS","FOLLOWS","MENTIONS");
    public Map<String,Object> preferences(long actor) {
        accounts.active(actor,false);
        return map("lockVersion",accounts.settings(actor).lockVersion(),"mentionScope",sql.db.queryForObject("""
            SELECT COALESCE(MAX(mention_scope),'EVERYONE') FROM user_message_settings WHERE user_id=?
            """,String.class,actor),"disabled",CHANNELS.stream().filter(k->!InteractionEvents.enabled(sql,actor,k)).toList(),
            "muted",sql.db.queryForList("SELECT CAST(target_id AS CHAR) FROM notification_mutes WHERE user_id=? AND released_at IS NULL",String.class,actor));
    }

    @Transactional
    public Map<String,Object> preferences(long actor,Preferences prefs){
        accounts.active(actor,true);
        if(prefs.mentionScope()==null || prefs.disabled()==null || prefs.disabled().stream().anyMatch(k->k==null || !CHANNELS.contains(k)))
            throw ApiException.invalid("互动设置无效");
        if(prefs.lockVersion()!=null && prefs.lockVersion()!=accounts.settings(actor).lockVersion())
            throw ApiException.conflict("设置已更新，请刷新后重试");
        String scope=prefs.mentionScope().name(),json=CommunitySourceHash.json(prefs.disabled());
        sql.db.update("""
            INSERT INTO user_message_settings(user_id,mention_scope,interaction_disabled,lock_version) VALUES(?,?,?,1)
            ON DUPLICATE KEY UPDATE mention_scope=?,interaction_disabled=?,lock_version=lock_version+1
            """,actor,scope,json,scope,json);
        sync.emit(actor,"SETTINGS_CHANGED",null);
        return preferences(actor);
    }

    @Transactional
    public Map<String,Object> mute(long actor,long resource,boolean add){
        accounts.active(actor,true);
        if(add){
            if(!visible(sql,resource))throw ApiException.missing();
            sql.db.update("""
                INSERT INTO notification_mutes(user_id,target_type,target_id,muted_at) VALUES(?,'RESOURCE',?,UTC_TIMESTAMP(3))
                ON DUPLICATE KEY UPDATE muted_at=UTC_TIMESTAMP(3),released_at=NULL
                """,actor,resource);
        }else sql.db.update("UPDATE notification_mutes SET released_at=UTC_TIMESTAMP(3) WHERE user_id=? AND target_id=?",actor,resource);
        sync.emit(actor,"SETTINGS_CHANGED",null);
        return preferences(actor);
    }
}
