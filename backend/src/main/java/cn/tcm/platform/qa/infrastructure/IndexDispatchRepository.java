package cn.tcm.platform.qa.infrastructure;

import cn.tcm.platform.qa.domain.*;
import com.fasterxml.jackson.databind.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;

/** Always lock job before dispatch. Publication never changes business attempts. */
@Repository
public class IndexDispatchRepository {
    public record Publication(long dispatchId,long jobId,long version,String owner,String streamKey,String message){}
    private final JdbcTemplate db;private final TransactionTemplate tx;private final ObjectMapper json;private final String namespace;
    public IndexDispatchRepository(JdbcTemplate db,PlatformTransactionManager manager,ObjectMapper json,IndexRedisProperties properties){
        this.db=db;this.tx=new TransactionTemplate(manager);tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);this.json=json;this.namespace=properties.namespace();
    }
    private static long num(Map<String,Object> row,String key){return ((Number)row.get(key)).longValue();}
    public Publication claim(String owner,String configHash){
        if(owner==null||!owner.matches("[A-Za-z0-9_-]{1,64}")||configHash==null||!configHash.matches("[a-f0-9]{64}"))throw new IllegalArgumentException("Invalid publication configuration");
        return tx.execute(s->{
            var jobs=db.queryForList("""
                SELECT j.* FROM async_jobs j WHERE j.job_type IN ('VECTOR_INDEX','GRAPH_SYNC','REMOVE_INDEX')
                 AND j.status IN ('QUEUED','RETRY_WAIT') AND j.available_at<=UTC_TIMESTAMP(3)
                 AND JSON_TYPE(JSON_EXTRACT(j.payload,'$.contractVersion'))='INTEGER'
                 AND JSON_EXTRACT(j.payload,'$.contractVersion')=2
                 AND JSON_UNQUOTE(JSON_EXTRACT(j.payload,'$.namespace'))=?
                 AND JSON_UNQUOTE(JSON_EXTRACT(j.payload,'$.configHash'))=?
                 AND (NOT EXISTS(SELECT 1 FROM rag_index_dispatches d WHERE d.job_id=j.id)
                   OR EXISTS(SELECT 1 FROM rag_index_dispatches d WHERE d.job_id=j.id AND d.namespace=?
                    AND ((d.state='WAITING' AND d.next_publish_at<=UTC_TIMESTAMP(3))
                     OR (d.state='SENT' AND d.next_publish_at<=UTC_TIMESTAMP(3) AND d.published_at<=UTC_TIMESTAMP(3)-INTERVAL 30 SECOND)
                     OR (d.state='PUBLISHING' AND d.lease_until<=UTC_TIMESTAMP(3)))))
                 ORDER BY j.id LIMIT 100 FOR UPDATE SKIP LOCKED
                """,namespace,configHash,namespace);
            for(var j:jobs){
                JsonNode p;try{p=json.readTree(j.get("payload").toString());IndexExecutionContracts.fields(p,"contractVersion","namespace","jobType","generationId","configHash","targetId","targetEpoch","traceId");}
                catch(Exception invalid){continue;}
                if(!Objects.equals(p.path("jobType").asText(),j.get("job_type")))continue;
                long generation;try{generation=Long.parseLong(IndexExecutionContracts.id(p,"generationId"));}catch(IllegalArgumentException e){continue;}
                var gs=db.queryForList("SELECT * FROM rag_index_generations WHERE id=? AND config_hash=?",generation,configHash);
                if(gs.isEmpty())continue;var g=gs.get(0);boolean remove="REMOVE_INDEX".equals(j.get("job_type"));
                if(!remove&&!Set.of("BUILDING","ACTIVE").contains(g.get("status")))continue;
                try{var cfg=json.readTree(g.get("config").toString());if(!namespace.equals(cfg.path("namespace").asText())||!configHash.equals(IndexManifest.hash(cfg)))continue;}catch(Exception invalid){continue;}
                long job=num(j,"id");
                var message=json.createObjectNode().put("schemaVersion",1).put("namespace",namespace).put("dispatchId","1").put("dispatchVersion",1).put("jobId",Long.toString(job)).put("jobType",j.get("job_type").toString()).put("generationId",Long.toString(generation));
                message.set("targetId",p.get("targetId"));message.set("targetEpoch",p.get("targetEpoch"));message.set("traceId",p.get("traceId"));
                try{IndexExecutionContracts.message(message);}catch(IllegalArgumentException invalid){continue;}
                if(!p.get("targetId").isNull()&&db.queryForObject("SELECT COUNT(*) FROM rag_index_targets WHERE id=? AND target_epoch=? AND generation_id=? AND revision_id=? AND state<>'EXCLUDED'",Long.class,Long.parseLong(p.path("targetId").asText()),p.path("targetEpoch").longValue(),generation,j.get("revision_id"))!=1)continue;
                var slots=db.queryForList("SELECT * FROM rag_index_dispatches WHERE job_id=? AND namespace=? FOR UPDATE SKIP LOCKED",job,namespace);
                if(slots.isEmpty()){
                    if(db.queryForObject("SELECT COUNT(*) FROM rag_index_dispatches WHERE job_id=?",Long.class,job)!=0)continue;
                    db.update("INSERT INTO rag_index_dispatches(job_id,namespace,next_publish_at,dispatch_version) SELECT id,?,available_at,state_version+1 FROM async_jobs WHERE id=?",namespace,job);
                    slots=db.queryForList("SELECT * FROM rag_index_dispatches WHERE job_id=? FOR UPDATE SKIP LOCKED",job);
                }
                if(slots.isEmpty())continue;var d=slots.get(0);long id=num(d,"id"),version=num(d,"dispatch_version");
                int changed=db.update("""
                    UPDATE rag_index_dispatches SET state='PUBLISHING',publish_owner=?,lease_until=UTC_TIMESTAMP(3)+INTERVAL 30 SECOND
                     WHERE id=? AND dispatch_version=? AND ((state='WAITING' AND next_publish_at<=UTC_TIMESTAMP(3))
                      OR (state='SENT' AND next_publish_at<=UTC_TIMESTAMP(3) AND published_at<=UTC_TIMESTAMP(3)-INTERVAL 30 SECOND)
                      OR (state='PUBLISHING' AND lease_until<=UTC_TIMESTAMP(3)))
                    """,owner,id,version);
                if(changed!=1)continue;
                message.put("dispatchId",Long.toString(id)).put("dispatchVersion",version);IndexExecutionContracts.message(message);
                return new Publication(id,job,version,owner,"q1:"+namespace+":stream:"+(remove?"remove":"build")+":v1",IndexManifest.canonical(message));
            }
            return null;
        });
    }
    private boolean liveJob(long job){return !db.queryForList("SELECT id FROM async_jobs WHERE id=? AND status IN ('QUEUED','RETRY_WAIT','RUNNING') FOR UPDATE",job).isEmpty();}
    public boolean sent(Publication p,String streamId){
        if(streamId==null||!streamId.matches("[0-9]{1,20}-[0-9]{1,20}"))throw new IllegalArgumentException("Invalid stream receipt");
        return tx.execute(s->{if(!liveJob(p.jobId()))return false;
            return db.update("UPDATE rag_index_dispatches SET state='SENT',publish_owner=NULL,lease_until=NULL,last_stream_id=?,published_at=UTC_TIMESTAMP(3),next_publish_at=UTC_TIMESTAMP(3)+INTERVAL 30 SECOND,error_code=NULL WHERE id=? AND job_id=? AND state='PUBLISHING' AND publish_owner=? AND dispatch_version=? AND lease_until>UTC_TIMESTAMP(3)",streamId,p.dispatchId(),p.jobId(),p.owner(),p.version())==1;
        });
    }
    public boolean failed(Publication p){return tx.execute(s->{if(!liveJob(p.jobId()))return false;
        return db.update("UPDATE rag_index_dispatches SET state='WAITING',publish_owner=NULL,lease_until=NULL,next_publish_at=DATE_ADD(UTC_TIMESTAMP(3),INTERVAL LEAST(30,POW(2,LEAST(publish_failures,5))) SECOND),publish_failures=publish_failures+1,error_code='REDIS_UNAVAILABLE' WHERE id=? AND job_id=? AND state='PUBLISHING' AND publish_owner=? AND dispatch_version=? AND lease_until>UTC_TIMESTAMP(3)",p.dispatchId(),p.jobId(),p.owner(),p.version())==1;
    });}
    /** Future retry/terminal writers call these only in their already locked business transaction. */
    public boolean reschedule(long job,long version,Instant due){
        IndexOutbox.requireTransaction();var rows=db.queryForList("SELECT * FROM async_jobs WHERE id=? AND status='RETRY_WAIT' AND available_at=? FOR UPDATE",job,Timestamp.from(due));if(rows.isEmpty())return false;
        return db.update("UPDATE rag_index_dispatches SET dispatch_version=dispatch_version+1,state='WAITING',next_publish_at=?,publish_owner=NULL,lease_until=NULL,publish_failures=0,error_code=NULL WHERE job_id=? AND dispatch_version=?",Timestamp.from(due),job,version)==1;
    }
    public boolean handled(long job,long version){
        IndexOutbox.requireTransaction();if(db.queryForList("SELECT id FROM async_jobs WHERE id=? AND status IN ('SUCCEEDED','CANCELLED','DEAD') FOR UPDATE",job).isEmpty())return false;
        return db.update("UPDATE rag_index_dispatches SET state='HANDLED',publish_owner=NULL,lease_until=NULL WHERE job_id=? AND dispatch_version=?",job,version)==1;
    }
}
