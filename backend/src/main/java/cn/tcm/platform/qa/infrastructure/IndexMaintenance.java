package cn.tcm.platform.qa.infrastructure;

import cn.tcm.platform.qa.application.IndexGenerationService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.*;
import java.util.*;

@Component
@ConditionalOnProperty(name={"tcm.jobs.enabled","tcm.index.jobs-enabled"},havingValue="true")
public class IndexMaintenance implements SmartLifecycle {
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger(IndexMaintenance.class);
    private final ThreadPoolTaskScheduler scheduler=new ThreadPoolTaskScheduler();
    private final IndexGenerationService generations;
    private final IndexOutbox outbox;
    private final IndexRepository ledger;
    private final TransactionTemplate tx;
    private final JdbcTemplate db;
    private final String namespace;
    private volatile boolean running;
    public IndexMaintenance(IndexGenerationService generations,IndexOutbox outbox,IndexRepository ledger,
                            PlatformTransactionManager manager,JdbcTemplate db,IndexRedisProperties props){
        this.generations=generations;this.outbox=outbox;this.ledger=ledger;this.db=db;tx=new TransactionTemplate(manager);namespace=props.namespace();
    }
    public void start(){
        scheduler.setDaemon(true);scheduler.setThreadNamePrefix("index-catalog-");scheduler.initialize();running=true;
        scheduler.scheduleWithFixedDelay(()->{
            try{sweep();generations.maintain();}catch(RuntimeException unavailable){LOG.warn("Index catalog maintenance deferred");}
        },Instant.now().plusSeconds(5),Duration.ofSeconds(10));
    }
    public void stop(){running=false;scheduler.shutdown();}
    public boolean isRunning(){return running;}
    public void sweep(){
        tx.executeWithoutResult(s->{
            var rows=db.queryForList("""
                SELECT a.id,a.generation_id FROM rag_index_artifacts a JOIN rag_index_generations g ON g.id=a.generation_id
                WHERE JSON_UNQUOTE(JSON_EXTRACT(g.config,'$.namespace'))=?
                AND (a.status='DELETE_PENDING' OR (a.status='DELETED' AND a.updated_at<UTC_TIMESTAMP(3)-INTERVAL 1 DAY))
                AND NOT EXISTS(SELECT 1 FROM rag_index_targets t WHERE t.graph_artifact_id=a.id OR t.vector_artifact_id=a.id)
                AND NOT EXISTS(SELECT 1 FROM rag_index_cleanup_items i JOIN async_jobs j ON j.id=i.remove_job_id
                  WHERE i.artifact_id=a.id AND j.status IN ('QUEUED','RETRY_WAIT','RUNNING','DEAD'))
                ORDER BY a.id LIMIT 64 FOR UPDATE SKIP LOCKED
                """,namespace);
            var groups=new TreeMap<Long,List<Long>>();
            for(var row:rows)groups.computeIfAbsent(((Number)row.get("generation_id")).longValue(),k->new ArrayList<>()).add(((Number)row.get("id")).longValue());
            groups.forEach((generation,ids)->{
                long job=outbox.enqueueRemoval(generation,"sweep_"+UUID.randomUUID(),0,Instant.now());
                ledger.freezeCleanup(job,ids);
            });
        });
    }
}
