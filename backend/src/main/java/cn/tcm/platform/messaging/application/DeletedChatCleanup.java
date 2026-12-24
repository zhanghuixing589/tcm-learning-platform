package cn.tcm.platform.messaging.application;

import cn.tcm.platform.content.ContentSupport;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.*;
import java.time.*;
import static cn.tcm.platform.content.ContentSupport.*;

/** Keep sequence, client receipts and references. Forwarded messages own their independent copies. */
@Component
@ConditionalOnProperty(name="tcm.messaging.enabled",havingValue="true")
public class DeletedChatCleanup {
    private final ContentSupport sql;
    private final Clock clock;
    private static final String BOTH="""
        (SELECT COUNT(*) FROM dm_participants p WHERE p.conversation_id=m.conversation_id
          AND (p.cleared_before_seq>=m.seq_no OR EXISTS
            (SELECT 1 FROM dm_message_hides h WHERE h.message_id=m.id AND h.user_id=p.user_id)))=2
        """;
    private static final String FREE="""
        AND NOT EXISTS(SELECT 1 FROM dm_evidence_snapshots e WHERE e.source_message_id=m.id)
        AND NOT EXISTS(SELECT 1 FROM dm_messages q WHERE q.conversation_id=m.conversation_id
            AND q.reply_to_message_id=m.id AND q.status='ACTIVE'
            AND EXISTS(SELECT 1 FROM dm_participants p WHERE p.conversation_id=q.conversation_id
              AND p.cleared_before_seq<q.seq_no AND NOT EXISTS
                (SELECT 1 FROM dm_message_hides h WHERE h.message_id=q.id AND h.user_id=p.user_id)))
        """;
    public DeletedChatCleanup(ContentSupport sql,Clock clock){this.sql=sql;this.clock=clock;}

    @Scheduled(cron="${tcm.messaging.deleted-chat-cleanup-cron:-}")
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void clean(){
        var now=LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC);
        // Start the grace period on first observation, never from message creation or list hiding.
        var candidates=sql.db.queryForList("""
            SELECT m.id FROM dm_messages m WHERE m.status='ACTIVE' AND m.purge_after_at IS NULL
            AND (m.sticker_id IS NOT NULL OR m.content_text IS NOT NULL OR EXISTS(SELECT 1 FROM dm_attachments a WHERE a.message_id=m.id)
                OR EXISTS(SELECT 1 FROM dm_message_shares s WHERE s.message_id=m.id)) AND
            """+BOTH+" ORDER BY m.id LIMIT 100 FOR UPDATE SKIP LOCKED",Long.class);
        for(long key:candidates)sql.db.update("UPDATE dm_messages SET purge_after_at=? WHERE id=?",now.plusDays(30),key);
        var ready=sql.db.queryForList("""
            SELECT m.id FROM dm_messages m WHERE m.status='ACTIVE' AND m.purge_after_at<=? AND
            """+BOTH+FREE+" ORDER BY m.purge_after_at,m.id LIMIT 100 FOR UPDATE SKIP LOCKED",Long.class,now);
        for(long key:ready){
            sql.db.update("DELETE FROM dm_attachments WHERE message_id=?",key);
            sql.db.update("DELETE FROM dm_message_shares WHERE message_id=?",key);
            sql.db.update("UPDATE dm_messages SET sticker_id=NULL,content_text=NULL,purge_after_at=NULL WHERE id=?",key);
        }
        if(!candidates.isEmpty() || !ready.isEmpty())
            org.slf4j.LoggerFactory.getLogger(getClass()).info("Deleted chat retention: {} scheduled, {} cleared",candidates.size(),ready.size());
    }
}
