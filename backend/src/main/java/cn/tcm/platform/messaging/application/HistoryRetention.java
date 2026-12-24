package cn.tcm.platform.messaging.application;

import cn.tcm.platform.content.ContentSupport;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.*;
import static cn.tcm.platform.content.ContentSupport.*;

/** Only advances a personal waterline. Never deletes messages, attachments or evidence. */
@Component
@ConditionalOnProperty(name="tcm.messaging.enabled",havingValue="true")
public class HistoryRetention {
    private final ContentSupport sql;
    private final MessageSync sync;
    private final TransactionTemplate tx;
    private final Clock clock;
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger(HistoryRetention.class);

    public HistoryRetention(ContentSupport sql,MessageSync sync,TransactionTemplate tx,Clock clock){
        this.sql=sql;
        this.sync=sync;
        this.tx=tx;
        this.clock=clock;
    }

    @Scheduled(fixedDelay=3600000,initialDelay=60000)
    public void run(){
        var now=LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC);
        long upper=sql.count("SELECT COALESCE(MAX(user_id),0) FROM user_message_settings");
        long cursor=0;
        int changed=0,failed=0;
        while(cursor<upper){
            var users=sql.db.queryForList("""
                SELECT user_id FROM user_message_settings WHERE user_id>? AND user_id<=?
                AND retention_mode<>'OFF' ORDER BY user_id LIMIT 100
                """,Long.class,cursor,upper);
            if(users.isEmpty())break;
            for(long actor:users){
                cursor=actor;
                try { changed+=clean(actor,now); }
                catch(RuntimeException failure){ failed++; }
            }
        }
        if(changed+failed>0)LOG.info("History retention: {} conversations advanced, {} accounts failed",changed,failed);
    }

    public int clean(long actor,LocalDateTime now){
        return tx.execute(status->{
            if(sql.db.queryForList("SELECT id FROM sys_users WHERE id=? AND status='ACTIVE' FOR UPDATE",actor).isEmpty())return 0;
            var modes=sql.db.queryForList("SELECT retention_mode FROM user_message_settings WHERE user_id=? FOR UPDATE",String.class,actor);
            if(modes.isEmpty())return 0;
            LocalDateTime cutoff=switch(modes.get(0)){
                case "D30" -> now.minusDays(30);
                case "D90" -> now.minusDays(90);
                case "D180" -> now.minusDays(180);
                case "Y1" -> now.minusYears(1);
                default -> null;
            };
            if(cutoff==null)return 0;
            // Stop at the first retained message even if timestamps arrive out of order.
            var rows=sql.db.queryForList("""
                SELECT p.conversation_id,c.last_seq,
                    COALESCE((SELECT MIN(m.seq_no)-1 FROM dm_messages m WHERE m.conversation_id=c.id
                      AND m.seq_no>p.cleared_before_seq AND m.created_at>=?),c.last_seq) boundary_seq
                FROM dm_participants p JOIN dm_conversations c ON p.conversation_id=c.id
                JOIN dm_messages first_old ON first_old.conversation_id=c.id AND first_old.seq_no=p.cleared_before_seq+1
                WHERE p.user_id=? AND c.status='ACTIVE' AND first_old.created_at<?
                ORDER BY p.conversation_id LIMIT 100
                """,cutoff,actor,cutoff);
            for(var row:rows){
                long thread=number(row.get("conversation_id")),seq=number(row.get("boundary_seq"));
                sql.db.update("""
                    UPDATE dm_participants SET cleared_before_seq=?,manual_unread=IF(?,0,manual_unread)
                    WHERE user_id=? AND conversation_id=? AND cleared_before_seq<?
                    """,seq,seq==number(row.get("last_seq")),actor,thread,seq);
                sync.emit(actor,"CONVERSATION_CHANGED",thread);
            }
            return rows.size();
        });
    }
}
