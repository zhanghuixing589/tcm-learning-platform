package cn.tcm.platform.messaging.infrastructure;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.messaging.domain.ConversationPair;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

import static cn.tcm.platform.content.ContentSupport.*;
import static cn.tcm.platform.messaging.application.DirectMessageTypes.*;

@Repository
public class DirectAccounts {
    private final ContentSupport sql;

    public DirectAccounts(ContentSupport sql) { this.sql = sql; }

    public static ApiException unavailable() {
        return new ApiException(403, "DM_UNAVAILABLE", "当前无法向该用户发送消息");
    }

    public void active(long actor, boolean lock) {
        var rows = sql.db.queryForList("SELECT status FROM sys_users WHERE id=?" + (lock ? " FOR UPDATE" : ""), actor);
        if (rows.isEmpty() || !"ACTIVE".equals(rows.get(0).get("status"))) throw ApiException.unauthorized();
    }

    public ConversationPair lock(long actor, long peer) {
        if (actor == peer) throw ApiException.invalid("不能给自己发送私信或拉黑自己");
        if (peer < 1) throw ApiException.missing();
        var pair = ConversationPair.of(actor, peer);
        for (long user : new long[]{pair.lowId(), pair.highId()}) {
            if (user == actor) active(actor, true);
            else if (sql.db.queryForList("SELECT id FROM sys_users WHERE id=? FOR UPDATE", peer).isEmpty())
                throw ApiException.missing();
        }
        return pair;
    }

    public boolean reachable(long actor, long peer) {
        return sql.count("SELECT COUNT(*) FROM sys_users WHERE id=? AND status='ACTIVE'", peer) == 1
                && !BlockRelations.blocked(sql.db, actor, peer);
    }

    public boolean follows(long from, long to) {
        return sql.count("SELECT COUNT(*) FROM user_follows WHERE follower_id=? AND followed_id=?", from, to)>0;
    }

    public Settings settings(long owner) {
        var rows = sql.db.query("SELECT dm_scope,lock_version FROM user_message_settings WHERE user_id=?",
                (rs,n) -> new Settings(Scope.valueOf(rs.getString(1)), rs.getLong(2)), owner);
        return rows.isEmpty() ? new Settings(Scope.EVERYONE, 0) : rows.get(0);
    }

    public Settings changeScope(long actor, Scope scope, Long version) {
        if (scope == null || version == null || version < 0) throw ApiException.invalid("请提供有效的接收范围和版本");
        active(actor, true);
        sql.db.update("INSERT IGNORE INTO user_message_settings(user_id) VALUES(?)", actor);
        if (sql.db.update("""
            UPDATE user_message_settings SET dm_scope=?,lock_version=lock_version+1
            WHERE user_id=? AND lock_version=?
            """, scope.name(), actor, version) != 1) throw ApiException.conflict("设置已更新，请刷新后重试");
        return settings(actor);
    }

    public static Peer peer(Map<String,Object> row) {
        String id = sid(row.get("peer_id"));
        boolean active = "ACTIVE".equals(row.get("account_status"));
        return new Peer(id, active ? (String) row.get("nickname") : "账号不可用",
                active && row.get("avatar_path") != null ? "/api/v1/users/"+id+"/avatar" : null);
    }

    public List<Peer> blocked(long actor) {
        return sql.db.queryForList("""
            SELECT u.id peer_id,u.nickname,u.avatar_path,u.status account_status
            FROM user_blocks b JOIN sys_users u ON u.id=b.blocked_id
            WHERE b.blocker_id=? AND b.active_slot=1 ORDER BY b.id DESC
            """, actor).stream().map(DirectAccounts::peer).toList();
    }

    public void block(long actor, long other, boolean add, java.time.LocalDateTime now) {
        var pair = lock(actor, other);
        if (!add) {
            sql.db.update("UPDATE user_blocks SET released_at=GREATEST(?,blocked_at) WHERE blocker_id=? AND blocked_id=? AND active_slot=1",
                    now, actor, other);
            return;
        }
        sql.db.update("""
            INSERT INTO user_blocks(blocker_id,blocked_id,blocked_at) VALUES(?,?,?)
            ON DUPLICATE KEY UPDATE id=id
            """, actor, other, now);
        sql.db.update("DELETE FROM user_follows WHERE (follower_id=? AND followed_id=?) OR (follower_id=? AND followed_id=?)",
                actor, other, other, actor);
        sql.db.update("""
            UPDATE dm_requests r JOIN dm_conversations c ON c.id=r.conversation_id
            SET r.status='BLOCKED',r.decided_at=?,r.lock_version=r.lock_version+1
            WHERE c.user_low_id=? AND c.user_high_id=? AND r.pending_slot=1
            """, now, pair.lowId(), pair.highId());
        sql.db.update("""
            UPDATE dm_conversations SET status='CLOSED',lock_version=lock_version+1
            WHERE user_low_id=? AND user_high_id=? AND status='REQUESTING'
            """, pair.lowId(), pair.highId());
        InteractionEvents.block(sql,actor,other);
        // Also cover old writers without structured actor fields.
        sql.db.update("""
            UPDATE community_comments c JOIN user_notifications n ON n.event_key=CONCAT('comment-published:',c.id)
            SET n.hidden_at=? WHERE n.hidden_at IS NULL AND n.kind IN ('POST_COMMENT','COMMENT_REPLY')
              AND ((n.user_id=? AND c.user_id=?) OR (n.user_id=? AND c.user_id=?))
            """, now, actor, other, other, actor);
    }
}
