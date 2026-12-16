package cn.tcm.platform.qa.infrastructure;

import com.fasterxml.jackson.databind.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Supplier;

/** Only numeric display aggregates leave SQL. Callers always obtain the current version first. */
@Service
public class IndexSummaryCache {
    public record Summary(String version,long asOf,long total,long completed,long failed,long pendingCleanup){}
    private final StringRedisTemplate redis;
    private final String prefix;
    private final ObjectMapper json;
    private final JdbcTemplate db;
    private volatile long retryAt;
    private final LongAdder hits=new LongAdder(),misses=new LongAdder(),fallbacks=new LongAdder();
    public IndexSummaryCache(@Qualifier("cacheRedisTemplate") ObjectProvider<StringRedisTemplate> cache,IndexRedisProperties p,ObjectMapper json,JdbcTemplate db){
        this.redis=cache.getIfAvailable();this.prefix="q1:"+p.namespace()+":cache:v1:";this.db=db;this.json=json;
    }
    public Map<String,Long> metrics(){return Map.of("hit",hits.sum(),"miss",misses.sum(),"fallback",fallbacks.sum());}
    private void failed(){retryAt=System.currentTimeMillis()+3000;}
    private static void after(Runnable action){
        if(TransactionSynchronizationManager.isSynchronizationActive())
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){public void afterCommit(){action.run();}});
        else action.run();
    }
    private Summary lookup(String key,String version,int ttl,int jitter,Supplier<Summary> sql){
        if(redis==null||retryAt>System.currentTimeMillis()){fallbacks.increment();return sql.get();}
        boolean populate=false;
        try{
            String raw=redis.opsForValue().get(key);
            if(raw!=null&&raw.getBytes(StandardCharsets.UTF_8).length<=32768){
                try{
                    var node=json.readTree(raw);
                    if(node.size()==6&&version.equals(node.path("version").textValue())&&
                        List.of("asOf","total","completed","failed","pendingCleanup").stream().allMatch(k->node.path(k).isIntegralNumber()&&node.path(k).canConvertToLong()&&node.path(k).longValue()>=0)){
                        var value=json.treeToValue(node,Summary.class);
                        if(value.completed<=value.total){hits.increment();return value;}
                    }
                }catch(Exception malformed){/* repair from SQL */}
            }
            misses.increment();
            populate=Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key+":fill","1",Duration.ofMillis(350)));
        }catch(RuntimeException unavailable){failed();fallbacks.increment();}
        var value=sql.get();
        if(populate)after(()->{
            try{redis.opsForValue().set(key,json.writeValueAsString(value),Duration.ofSeconds(ttl+ThreadLocalRandom.current().nextInt(jitter+1)));}
            catch(Exception unavailable){failed();}
        });
        return value;
    }
    public void evictJob(long id,long oldVersion){
        if(redis!=null)after(()->{try{redis.delete(prefix+"job-progress:"+id+":"+oldVersion);}catch(RuntimeException ignored){failed();}});
    }
    private Summary aggregate(String version,String sql,long id){
        return db.queryForObject(sql,(row,i)->new Summary(version,System.currentTimeMillis(),row.getLong(1),row.getLong(2),row.getLong(3),row.getLong(4)),id);
    }
    public Summary job(long id,long state,boolean cleanup){
        String v=Long.toString(state);
        return lookup(prefix+"job-progress:"+id+":"+v,v,3,2,()->aggregate(v,cleanup?
            "SELECT COUNT(*),SUM(status='DELETED'),SUM(status='ERROR'),SUM(status<>'DELETED') FROM rag_index_cleanup_items WHERE remove_job_id=?":
            "SELECT COUNT(*),SUM(b.state='VERIFIED'),0,0 FROM rag_index_batches b JOIN rag_index_artifacts a ON a.id=b.artifact_id JOIN async_jobs j ON j.id=a.job_id JOIN async_job_attempts t ON t.id=a.attempt_id AND t.attempt_no=j.attempt_count WHERE j.id=?",id));
    }
    public Summary generation(long id,long epoch,long catalog,long head){
        String v=epoch+":"+catalog+":"+head;
        return lookup(prefix+"generation-summary:"+id+":"+v,v,5,2,()->aggregate(v,"""
            SELECT COUNT(t.id),SUM(t.state='READY'),SUM(t.last_error IS NOT NULL AND t.state<>'EXCLUDED'),
             (SELECT COUNT(*) FROM rag_index_artifacts a WHERE a.generation_id=g.id AND a.status='DELETE_PENDING')
            FROM rag_index_generations g LEFT JOIN rag_index_targets t ON t.generation_id=g.id WHERE g.id=? GROUP BY g.id
            """,id));
    }
    public Summary snapshot(long id,String hash){
        return lookup(prefix+"snapshot:"+id+":"+hash,hash,1800,300,()->aggregate(hash,
            "SELECT expected_vector_count+expected_graph_count,0,0,0 FROM rag_index_snapshots WHERE id=?",id));
    }
}
