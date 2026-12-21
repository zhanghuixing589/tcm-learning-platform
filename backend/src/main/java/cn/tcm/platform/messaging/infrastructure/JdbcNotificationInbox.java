package cn.tcm.platform.messaging.infrastructure;

import cn.tcm.platform.common.PageResult;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.messaging.application.NotificationInbox;
import cn.tcm.platform.messaging.domain.NotificationPath;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;

import static cn.tcm.platform.content.ContentSupport.*;

@Repository
public class JdbcNotificationInbox implements NotificationInbox {
    private static final String COLUMNS = "SELECT id,kind,title,body,resource_id,relative_path,read_at,created_at ";
    private static final String VISIBLE = " WHERE user_id=? AND hidden_at IS NULL AND (expires_at IS NULL OR expires_at>?)";
    private static final String INBOX = "FROM user_notifications" + VISIBLE;
    private final ContentSupport sql;

    public JdbcNotificationInbox(ContentSupport sql) {
        this.sql = sql;
    }

    private static LocalDateTime timestamp(Instant now) {
        return LocalDateTime.ofInstant(now, ZoneOffset.UTC);
    }

    private static Map<String, Object> view(Map<String, Object> row) {
        return map("id", sid(row.get("id")), "kind", row.get("kind"), "title", row.get("title"),
                "body", row.get("body"), "resourceId", sid(row.get("resource_id")),
                "relativePath", NotificationPath.safePath(row.get("relative_path")),
                "readAt", utc(row.get("read_at")), "createdAt", utc(row.get("created_at")));
    }

    @Override
    public Map<String, Object> own(long owner, long id, Instant now) {
        return view(sql.row(COLUMNS + INBOX + " AND id=?", owner, timestamp(now), id));
    }

    @Override
    public long unread(long owner, Instant now) {
        return sql.count("SELECT COUNT(*) " + INBOX + " AND read_at IS NULL", owner, timestamp(now));
    }

    @Override
    public PageResult<Map<String, Object>> list(long owner, String status, int page, int size, Instant now) {
        int offset = PageResult.offset(page, size);
        String source = INBOX + switch (status) {
            case "READ" -> " AND read_at IS NOT NULL";
            case "UNREAD" -> " AND read_at IS NULL";
            default -> "";
        };
        var at = timestamp(now);
        long count = sql.count("SELECT COUNT(*) " + source, owner, at);
        var rows = sql.db.queryForList(COLUMNS + source + " ORDER BY id DESC LIMIT ? OFFSET ?", owner, at, size, offset);
        return new PageResult<>(page, size, count, rows.stream().map(JdbcNotificationInbox::view).toList());
    }

    @Override
    public Map<String, Object> read(long owner, long id, Instant now) {
        var at = timestamp(now);
        sql.db.update("UPDATE user_notifications SET read_at=?" + VISIBLE
                + " AND id=? AND read_at IS NULL AND event_version=0", at, owner, at, id);
        return own(owner, id, now);
    }
}
