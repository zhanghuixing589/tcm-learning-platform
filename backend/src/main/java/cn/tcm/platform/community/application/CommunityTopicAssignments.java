package cn.tcm.platform.community.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import org.springframework.stereotype.Component;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.id;

/** Topic membership belongs to a content revision, never to a mutable publication profile. */
@Component
public class CommunityTopicAssignments {
    public record TopicRef(String id, String name, String kind, boolean active) {}
    private final ContentSupport sql;
    public CommunityTopicAssignments(ContentSupport sql) { this.sql = sql; }
    public List<TopicRef> read(long revision) {
        return sql.db.query("""
                SELECT t.id,t.name,t.kind,t.active FROM community_revision_topics a
                JOIN community_topics t ON t.id=a.topic_id WHERE a.revision_id=? ORDER BY t.sort_order,t.name,t.id
                """, (rs,n) -> new TopicRef(rs.getString("id"), rs.getString("name"), rs.getString("kind"), rs.getBoolean("active")), revision);
    }
    public void replace(long revision, List<String> requested, Long prior) {
        // Old clients omit topicIds: inherit the previous version. [] explicitly clears the selection.
        var existing = prior == null ? List.<TopicRef>of() : read(prior);
        var ids = new TreeSet<Long>();
        if (requested == null) existing.forEach(topic -> ids.add(id(topic.id())));
        else {
            if (requested.size() > 50) throw ApiException.invalid("话题参数过多");
            for (String value : requested) ids.add(id(value));
        }
        if (ids.size() > 5) throw ApiException.invalid("最多选择5个话题");
        var retained = new HashSet<Long>(); existing.forEach(topic -> retained.add(id(topic.id())));
        for (long topic : ids) {
            var rows = sql.db.queryForList("SELECT active FROM community_topics WHERE id=? FOR UPDATE", Integer.class, topic);
            if (rows.isEmpty()) throw ApiException.invalid("所选话题不存在，请重新选择");
            if (rows.get(0) != 1 && !retained.contains(topic)) throw ApiException.conflict("所选话题已归档，请移除后重试");
        }
        sql.db.update("DELETE FROM community_revision_topics WHERE revision_id=?", revision);
        for (long topic : ids) sql.db.update("INSERT INTO community_revision_topics(revision_id,topic_id) VALUES(?,?)", revision, topic);
    }
}
