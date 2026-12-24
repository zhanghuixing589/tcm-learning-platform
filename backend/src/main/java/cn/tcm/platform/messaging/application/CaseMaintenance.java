package cn.tcm.platform.messaging.application;

import cn.tcm.platform.content.ContentSupport;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.time.*;
import static cn.tcm.platform.content.ContentSupport.*;

@Service
@ConditionalOnProperty(name="tcm.messaging.enabled",havingValue="true")
public class CaseMaintenance {
    private final ContentSupport sql;
    private final Clock clock;
    public CaseMaintenance(ContentSupport sql,Clock clock){this.sql=sql;this.clock=clock;}

    @Scheduled(initialDelay=90000,fixedDelay=60000)
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void run(){
        var now=LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC);
        for(var c:sql.db.queryForList("""
            SELECT id,reporter_id,lock_version FROM dm_governance_cases
            WHERE status='EVIDENCE' AND due_at<=? ORDER BY due_at LIMIT 50 FOR UPDATE SKIP LOCKED
            """,now)){
            var key=c.get("id");
            sql.db.update("""
                UPDATE dm_governance_cases SET status='HANDLING',due_at=NULL,lock_version=lock_version+1,
                  public_result='补证期限已过，案件待处理' WHERE id=?
                """,key);
            sql.db.update("""
                INSERT INTO dm_case_events(case_id,action,previous_state,next_state,request_key,request_hash,result_version,occurred_at)
                VALUES(?,'timeout','EVIDENCE','HANDLING',?,UNHEX(SHA2('timeout',256)),?,?)
                """,key,"timeout:"+key,number(c.get("lock_version"))+1,now);
            MessageCases.notice(sql,number(c.get("reporter_id")),number(key),"补证期限已过，案件待处理。",now);
        }
        for(var p:sql.db.queryForList("""
            SELECT id,user_id,case_id FROM dm_penalties WHERE status='ACTIVE' AND ends_at<=?
            ORDER BY ends_at LIMIT 50 FOR UPDATE SKIP LOCKED
            """,now)){
            sql.db.update("UPDATE dm_penalties SET status='EXPIRED' WHERE id=?",p.get("id"));
            MessageCases.notice(sql,number(p.get("user_id")),number(p.get("case_id")),"一项私信限制已到期，其他有效措施仍适用。",now);
        }
        for(long key:sql.db.queryForList("""
            SELECT id FROM dm_governance_cases WHERE status='CLOSED' AND closed_at<=? AND erased_at IS NULL
            ORDER BY closed_at LIMIT 50 FOR UPDATE SKIP LOCKED
            """,Long.class,now.minusDays(180))){
            sql.db.update("DELETE FROM dm_evidence_snapshots WHERE case_id=?",key);
            sql.db.update("UPDATE dm_governance_cases SET erased_at=? WHERE id=?",now,key);
        }
        sql.db.update("""
            DELETE FROM dm_evidence_access WHERE accessed_at<=? AND NOT EXISTS
             (SELECT 1 FROM dm_governance_cases c WHERE c.id=case_id AND (closed_at IS NULL OR closed_at>?))
             LIMIT 500
            """,now.minusYears(3),now.minusYears(3));
        sql.db.update("""
            DELETE FROM dm_case_events WHERE case_id IN
             (SELECT id FROM dm_governance_cases WHERE status='CLOSED' AND closed_at<=?) LIMIT 500
            """,now.minusYears(3));
    }
}
