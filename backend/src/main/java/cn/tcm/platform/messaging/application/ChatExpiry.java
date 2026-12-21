package cn.tcm.platform.messaging.application;

import cn.tcm.platform.content.ContentSupport;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.time.*;

@Component
@ConditionalOnProperty(name="tcm.messaging.enabled",havingValue="true")
public class ChatExpiry {
    private final ContentSupport sql;
    private final Clock clock;

    public ChatExpiry(ContentSupport sql,Clock clock) {
        this.sql=sql;
        this.clock=clock;
    }

    @Scheduled(fixedDelay=10000)
    public void purge() {
        var now=LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC);
        // Snapshot candidates without range locks. Recheck eligibility under the primary-key write lock.
        var recalled=sql.db.queryForList("""
            SELECT id FROM dm_messages WHERE status='RECALLED' AND purge_after_at<=?
            ORDER BY purge_after_at,id LIMIT 100
            """,Long.class,now);
        for(long id:recalled) sql.db.update("""
            UPDATE dm_messages SET content_text=NULL,purge_after_at=NULL
            WHERE id=? AND status='RECALLED' AND purge_after_at<=?
            """,id,now);
        var temporary=sql.db.queryForList("""
            SELECT id FROM dm_attachments WHERE status='TEMP' AND expires_at<=?
            ORDER BY expires_at,id LIMIT 50
            """,Long.class,now);
        for(long id:temporary) sql.db.update("""
            DELETE FROM dm_attachments WHERE id=? AND status='TEMP' AND expires_at<=?
            """,id,now);
    }
}
