package cn.tcm.platform.qa.infrastructure;

import cn.tcm.platform.qa.domain.IndexManifest;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;

/** SQL-only writer. Call inside the business transaction; never writes Redis. */
@Component
public class IndexOutbox {
    private final JdbcTemplate db;private final ObjectMapper json;private final String namespace;
    public IndexOutbox(JdbcTemplate db,ObjectMapper json,IndexRedisProperties properties){this.db=db;this.json=json;this.namespace=properties.namespace();}
    static void requireTransaction(){if(!TransactionSynchronizationManager.isActualTransactionActive())throw new IllegalStateException("Index outbox requires a business transaction");}
    @Transactional(propagation=Propagation.MANDATORY)
    public long enqueueBuild(String type,long target,long epoch,Instant due){
        requireTransaction();if(!Set.of("VECTOR_INDEX","GRAPH_SYNC").contains(type)||target<1||epoch<1)throw new IllegalArgumentException("Invalid index target");
        var rows=db.queryForList("SELECT * FROM rag_index_targets WHERE id=? AND target_epoch=? FOR UPDATE",target,epoch);
        if(rows.isEmpty())throw new IllegalArgumentException("Index target epoch conflict");var t=rows.get(0);
        long generation=((Number)t.get("generation_id")).longValue();var config=generation(generation,true);
        return enqueue(type,"q1:"+type+":"+target+":"+epoch,((Number)t.get("revision_id")).longValue(),generation,target,epoch,config,due);
    }
    @Transactional(propagation=Propagation.MANDATORY)
    public long enqueueRemoval(long generation,String eventId,int page,Instant due){
        requireTransaction();if(eventId==null||!eventId.matches("[A-Za-z0-9_-]{1,80}")||page<0)throw new IllegalArgumentException("Invalid removal event");
        return enqueue("REMOVE_INDEX","q1:remove:"+eventId+":"+generation+":"+page,null,generation,null,null,generation(generation,false),due);
    }
    private String generation(long generation,boolean build){
        var rows=db.queryForList("SELECT * FROM rag_index_generations WHERE id=?"+(build?" AND status IN ('BUILDING','ACTIVE')":""),generation);
        if(rows.isEmpty())throw new IllegalArgumentException("Index generation unavailable");var row=rows.get(0);
        try{var config=json.readTree(row.get("config").toString());String hash=row.get("config_hash").toString();
            if(!namespace.equals(config.path("namespace").asText())||!IndexManifest.hash(config).equals(hash))throw new IllegalArgumentException("Index configuration mismatch");return hash;
        }catch(java.io.IOException e){throw new IllegalArgumentException("Invalid index configuration");}
    }
    private long enqueue(String type,String key,Long revision,long generation,Long target,Long epoch,String hash,Instant due){
        if(due==null)throw new IllegalArgumentException("Missing due time");
        ObjectNode payload=json.createObjectNode().put("contractVersion",2).put("namespace",namespace).put("jobType",type).put("generationId",Long.toString(generation)).put("configHash",hash).put("traceId",UUID.randomUUID().toString());
        if(target==null)payload.putNull("targetId").putNull("targetEpoch");else payload.put("targetId",Long.toString(target)).put("targetEpoch",epoch);
        db.update("INSERT INTO async_jobs(job_type,idempotency_key,revision_id,payload,available_at) VALUES(?,?,?,?,?) ON DUPLICATE KEY UPDATE id=id",type,key,revision,IndexManifest.canonical(payload),Timestamp.from(due));
        var job=db.queryForMap("SELECT id,payload FROM async_jobs WHERE idempotency_key=? FOR UPDATE",key);
        try{
            var existing=json.readTree(job.get("payload").toString());
            for(String field:List.of("contractVersion","namespace","jobType","generationId","configHash","targetId","targetEpoch"))if(!existing.has(field)||!IndexManifest.canonical(payload.get(field)).equals(IndexManifest.canonical(existing.get(field))))throw new IllegalArgumentException("Index idempotency context conflict");
        }catch(java.io.IOException e){throw new IllegalArgumentException("Invalid existing index intent");}
        long id=((Number)job.get("id")).longValue();
        db.update("INSERT INTO rag_index_dispatches(job_id,namespace,next_publish_at,dispatch_version) SELECT j.id,?,j.available_at,j.state_version+1 FROM async_jobs j WHERE j.id=? ON DUPLICATE KEY UPDATE id=rag_index_dispatches.id",namespace,id);
        return id;
    }
}
