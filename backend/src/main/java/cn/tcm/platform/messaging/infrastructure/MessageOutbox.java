package cn.tcm.platform.messaging.infrastructure;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;

@Component
@EnableScheduling
@ConditionalOnProperty(name="tcm.messaging.enabled",havingValue="true")
public class MessageOutbox {
    public record Lease(long id,String token,MessageRelay.Hint hint) {}
    private final TransactionTemplate tx;
    private final JdbcTemplate db;
    private final MessageRelay relay;
    public MessageOutbox(TransactionTemplate tx,JdbcTemplate db,MessageRelay relay) {
        // SKIP LOCKED skips records, but under REPEATABLE READ two workers can
        // still hold conflicting gaps in ix_push_lease while moving rows to RUNNING.
        this.tx=new TransactionTemplate(Objects.requireNonNull(tx.getTransactionManager()),tx);
        this.tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.db=db;
        this.relay=relay;
    }

    public Lease claim(Long owner) {
        return tx.execute(status->{
            String token=UUID.randomUUID().toString();
            var candidates=db.query("""
                SELECT o.id,o.recipient_id,o.sync_event_id,e.user_seq,e.event_type
                FROM message_outbox_events o JOIN message_sync_events e ON e.id=o.sync_event_id
                WHERE (? IS NULL OR o.recipient_id=?) AND ((o.status='PENDING' AND o.available_at<=UTC_TIMESTAMP(3))
                   OR (o.status='RUNNING' AND o.lease_until<=UTC_TIMESTAMP(3)))
                ORDER BY o.id LIMIT 1 FOR UPDATE SKIP LOCKED
                """,(rs,i)->new Lease(rs.getLong(1),token,new MessageRelay.Hint(rs.getLong(2),
                       rs.getString(3),rs.getString(4),rs.getString(5))),owner,owner);
            if(candidates.isEmpty()) return null;
            Lease job=candidates.get(0);
            db.update("""
                UPDATE message_outbox_events SET status='RUNNING',run_token=?,attempt_count=attempt_count+1,
                 lease_until=UTC_TIMESTAMP(3)+INTERVAL 30 SECOND WHERE id=?
                """,token,job.id());
            return job;
        });
    }

    public boolean finish(Lease lease,boolean success) {
        return db.update("""
            UPDATE message_outbox_events SET status=IF(?,'DONE',IF(attempt_count>=6,'FAILED','PENDING')),
              error_code=IF(?,NULL,'RELAY_FAILED'),run_token=NULL,lease_until=NULL,
              available_at=TIMESTAMPADD(SECOND,POWER(2,LEAST(attempt_count,6)),UTC_TIMESTAMP(3))
            WHERE id=? AND status='RUNNING' AND run_token=? AND lease_until>UTC_TIMESTAMP(3)
            """,success,success,lease.id(),lease.token())==1;
    }

    public boolean requeue(long id) {
        return db.update("""
            UPDATE message_outbox_events SET status='PENDING',attempt_count=0,error_code=NULL,available_at=UTC_TIMESTAMP(3)
            WHERE id=? AND status='FAILED'
            """,id)==1;
    }

    @Scheduled(fixedDelayString="${tcm.messaging.dispatch-ms:500}")
    public void deliver() {
        for(int i=0;i<50;i++) {
            var lease=claim(null);
            if(lease==null) break;
            try { relay.publish(lease.hint()); }
            catch(Exception e) { finish(lease,false); continue; }
            finish(lease,true);
        }
    }
}
