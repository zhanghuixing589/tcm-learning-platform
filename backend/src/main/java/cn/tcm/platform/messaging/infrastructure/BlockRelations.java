package cn.tcm.platform.messaging.infrastructure;

import cn.tcm.platform.common.ApiException;
import org.springframework.jdbc.core.JdbcTemplate;

/** Writers must hold both account locks in ascending order before checking the relationship. */
public final class BlockRelations {
    private BlockRelations() {}

    public static boolean blocked(JdbcTemplate db, long a, long b) {
        return Boolean.TRUE.equals(db.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM user_blocks WHERE active_slot=1
                    AND ((blocker_id=? AND blocked_id=?) OR (blocker_id=? AND blocked_id=?)))
                """, Boolean.class, a, b, b, a));
    }

    public static void requireInteraction(JdbcTemplate db, long actor, long target) {
        if (actor != target && blocked(db, actor, target)) {
            throw new ApiException(403, "INTERACTION_UNAVAILABLE", "当前无法与该用户互动");
        }
    }
}
