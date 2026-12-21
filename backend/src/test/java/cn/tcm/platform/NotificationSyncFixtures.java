package cn.tcm.platform;

import org.springframework.jdbc.core.JdbcTemplate;

/** Called only for newly created test recipients about to be deleted by their fixture owner. */
final class NotificationSyncFixtures {
    private NotificationSyncFixtures() {}
    static void clear(JdbcTemplate db,long recipient) {
        db.update("DELETE FROM message_outbox_events WHERE recipient_id=?",recipient);
        db.update("DELETE FROM message_sync_events WHERE user_id=?",recipient);
        db.update("DELETE FROM user_message_settings WHERE user_id=?",recipient);
    }
}
