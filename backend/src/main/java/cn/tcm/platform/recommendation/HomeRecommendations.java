package cn.tcm.platform.recommendation;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.community.infrastructure.CommunityPostRepository;
import cn.tcm.platform.content.ContentSupport;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.util.*;

import static cn.tcm.platform.community.application.CommunitySectionService.*;
import static cn.tcm.platform.community.infrastructure.CommunityPostRepository.TYPES;
import static cn.tcm.platform.content.ContentSupport.*;
import static cn.tcm.platform.content.application.PublishedResourceAccess.*;

@Service
public class HomeRecommendations {
    private final ContentSupport c;
    private final CommunityPostRepository posts;
    private final ObjectMapper json;

    public HomeRecommendations(ContentSupport c, CommunityPostRepository posts, ObjectMapper json) {
        this.c = c;
        this.posts = posts;
        this.json = json;
    }

    private static final String PUBLIC = TYPES + " AND " + AVAILABLE + """
         AND NOT EXISTS (SELECT 1 FROM user_blocks ub WHERE ub.active_slot=1 AND
            ((ub.blocker_id=? AND ub.blocked_id=r.owner_id) OR (ub.blocked_id=? AND ub.blocker_id=r.owner_id)))
        """;
    private static final String NOT_HIDDEN = """
         AND NOT EXISTS (SELECT 1 FROM recommendation_feedback f WHERE f.user_id=? AND f.resource_id=r.id)
        """;
    private static final String ITEMS = JOINS + """
         JOIN recommendation_items i ON i.resource_id=r.id AND i.revision_id=p.id
         JOIN recommendation_requests req ON req.id=i.request_id
         WHERE req.scene='DISCOVER' AND req.user_id=? AND
        """ + PUBLIC;

    private void lockUser(long user) {
        c.row("SELECT id FROM sys_users WHERE id=? AND status='ACTIVE' FOR UPDATE", user);
    }

    // One row per current relationship. Refreshing a detail page cannot multiply its weight.
    private List<HomeRanking.Candidate> pool(long actor) {
        String sql = """
            WITH signals AS (
              SELECT resource_id,user_id,1 points FROM user_resource_history
                WHERE last_viewed_at>=UTC_TIMESTAMP(3)-INTERVAL 30 DAY
              UNION ALL SELECT resource_id,user_id,2 FROM resource_likes
                WHERE created_at>=UTC_TIMESTAMP(3)-INTERVAL 30 DAY
              UNION ALL SELECT resource_id,user_id,3 FROM resource_bookmarks
                WHERE created_at>=UTC_TIMESTAMP(3)-INTERVAL 30 DAY
            ), totals AS (
              SELECT x.resource_id, SUM(IF(x.user_id=?,x.points,0)) own_score,
                     SUM(IF(x.user_id<>?,x.points,0)) heat
              FROM signals x JOIN sys_users u ON u.id=x.user_id AND u.status='ACTIVE'
              JOIN content_resources source ON source.id=x.resource_id AND source.owner_id<>x.user_id
              GROUP BY x.resource_id
            )
            SELECT r.id,p.id revision,r.owner_id,cp.section_id,
                TIMESTAMPDIFF(DAY,COALESCE(r.published_at,p.created_at),UTC_TIMESTAMP(3)) age_days,
                COALESCE(t.own_score,0) own_score, COALESCE(t.heat,0) heat,
                (SELECT GROUP_CONCAT(rt.topic_id) FROM community_revision_topics rt
                 JOIN community_topics topic ON topic.id=rt.topic_id AND topic.active=1
                 WHERE rt.revision_id=p.id) topic_ids
            """ + JOINS + """
              JOIN community_post_profiles cp ON cp.resource_id=r.id
              LEFT JOIN totals t ON t.resource_id=r.id
              WHERE r.owner_id<>? AND
            """ + PUBLIC + NOT_HIDDEN + " ORDER BY COALESCE(r.published_at,p.created_at) DESC,r.id DESC";
        return c.db.query(sql, (rs,n) -> {
            var topics = new HashSet<Long>();
            String ids = rs.getString("topic_ids");
            if (ids != null) for (String id : ids.split(",")) topics.add(Long.parseLong(id));
            int signal = rs.getInt("own_score");
            return new HomeRanking.Candidate(rs.getLong("id"),rs.getLong("revision"),rs.getLong("owner_id"),
                    rs.getLong("section_id"),topics,signal,rs.getLong("heat"),rs.getLong("age_days"),signal>0);
        }, actor,actor,actor,actor,actor,actor);
    }

    private Map<String,Object> strategy() {
        String active = "SELECT id,config FROM recommendation_strategies WHERE active_scene='DISCOVER'";
        var rows = c.db.queryForList(active);
        if (!rows.isEmpty()) return rows.get(0);
        c.db.update("""
            INSERT INTO recommendation_strategies(scene,version_no,name,config,status)
            VALUES('DISCOVER',1,'首页文章与讨论',JSON_OBJECT('interest',60,'heat',30,'recent',10),'ACTIVE')
            ON DUPLICATE KEY UPDATE id=id
            """);
        rows = c.db.queryForList(active+" FOR SHARE");
        if (rows.isEmpty()) throw ApiException.conflict("首页推荐策略不可用");
        return rows.get(0);
    }

    @Transactional
    public Map<String,Object> discover(long actor,UUID key) {
        if (key==null) throw ApiException.invalid("缺少请求标识");
        lockUser(actor);
        var old = c.db.queryForList("SELECT id,scene FROM recommendation_requests WHERE user_id=? AND request_key=?",actor,key.toString());
        long request;
        if (!old.isEmpty()) {
            if (!"DISCOVER".equals(old.get(0).get("scene"))) throw ApiException.conflict("请求标识已使用");
            request=number(old.get(0).get("id"));
        } else {
            var strategy = strategy();
            HomeRanking.Config config;
            try { config=json.readValue(sid(strategy.get("config")),HomeRanking.Config.class); }
            catch (Exception invalid) { throw ApiException.conflict("首页推荐策略不可用"); }
            request=c.insert("INSERT INTO recommendation_requests(user_id,strategy_id,request_key,scene) VALUES(?,?,?,'DISCOVER')",
                    actor,strategy.get("id"),key.toString());
            int position=0;
            for (var pick : HomeRanking.rank(pool(actor),config)) {
                c.db.update("""
                    INSERT INTO recommendation_items(request_id,resource_id,revision_id,position,score,component_scores,reason_code,reason_text)
                    VALUES(?,?,?,?,?,JSON_OBJECT('interest',?,'heat',?,'recent',?),?,?)
                    """,request,pick.item().id(),pick.item().revision(),++position,pick.score(),
                        pick.interest(),pick.heat(),pick.recent(),pick.reason(),pick.text());
            }
        }
        return map("requestId",""+request,"items",items(actor," AND req.id=? ORDER BY i.position",request));
    }

    private List<Map<String,Object>> items(long actor,String suffix,long value) {
        var rows=c.db.queryForList("SELECT i.* "+ITEMS+NOT_HIDDEN+suffix,actor,actor,actor,actor,value);
        var viewer=new CommunityPostRepository.Grantee(actor,c.has(actor,POST),c.has(actor,PIN));
        var result=new ArrayList<Map<String,Object>>();
        for (var row:rows) {
            var post=posts.published(viewer,number(row.get("resource_id")),false);
            if (post!=null && post.revisionId().equals(sid(row.get("revision_id"))))
                result.add(map("id",sid(row.get("id")),"reason",row.get("reason_text"),"post",post,
                        "exposedAt",utc(row.get("exposed_at")),"clickedAt",utc(row.get("first_clicked_at"))));
        }
        return result;
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> history(long actor,int page) {
        if (page<1 || page>1000000) throw ApiException.invalid("页码无效");
        return items(actor," AND i.exposed_at IS NOT NULL ORDER BY i.exposed_at DESC,i.id DESC LIMIT 20 OFFSET ?",(page-1L)*20);
    }

    public enum Action { EXPOSE, CLICK, HIDE, UNDO }

    @Transactional
    public void act(long actor,long item,long resource,Action action) {
        lockUser(actor);
        String filter=action==Action.EXPOSE || action==Action.CLICK ? NOT_HIDDEN : "";
        var args=new ArrayList<Object>(List.of(actor,actor,actor,item,resource));
        if (!filter.isEmpty()) args.add(actor);
        var row=c.row("SELECT i.exposed_at,i.first_clicked_at "+ITEMS+" AND i.id=? AND r.id=? "+filter+" FOR UPDATE",args.toArray());
        if (action!=Action.EXPOSE && row.get("exposed_at")==null) throw ApiException.conflict("请先确认推荐已展示");
        switch (action) {
            case EXPOSE -> c.db.update("UPDATE recommendation_items SET exposed_at=UTC_TIMESTAMP(3) WHERE id=? AND exposed_at IS NULL",item);
            case CLICK -> {
                if (row.get("first_clicked_at")!=null) return;
                c.db.update("UPDATE recommendation_items SET first_clicked_at=UTC_TIMESTAMP(3) WHERE id=?",item);
                var key=UUID.nameUUIDFromBytes(("home-click:"+item).getBytes(StandardCharsets.UTF_8));
                c.db.update("""
                    INSERT INTO behavior_events(event_key,user_id,resource_id,recommendation_item_id,behavior_type,occurred_at)
                    VALUES(?,?,?,?,'RECOMMEND_CLICK',UTC_TIMESTAMP(3))
                    """,key.toString(),actor,resource,item);
            }
            case HIDE -> c.db.update("""
                INSERT INTO recommendation_feedback(user_id,resource_id,feedback_type) VALUES(?,?,'NOT_INTERESTED')
                ON DUPLICATE KEY UPDATE feedback_type='NOT_INTERESTED'
                """,actor,resource);
            case UNDO -> c.db.update("DELETE FROM recommendation_feedback WHERE user_id=? AND resource_id=? AND feedback_type='NOT_INTERESTED'",actor,resource);
        }
    }

    public List<Map<String,Object>> metrics(long actor) {
        c.require(actor,"recommendation:configure");
        return c.db.queryForList("""
            SELECT s.version_no AS version, COUNT(i.exposed_at) AS exposures, COUNT(i.first_clicked_at) AS clicks,
                   COUNT(i.first_clicked_at)/NULLIF(COUNT(i.exposed_at),0) AS ctr
            FROM recommendation_strategies s LEFT JOIN recommendation_requests req ON req.strategy_id=s.id
            LEFT JOIN recommendation_items i ON i.request_id=req.id
            WHERE s.scene='DISCOVER' GROUP BY s.id,s.version_no ORDER BY s.version_no DESC
            """);
    }
}
