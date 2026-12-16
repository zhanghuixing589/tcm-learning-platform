package cn.tcm.platform.qa.application;

import cn.tcm.platform.qa.domain.*;
import cn.tcm.platform.qa.infrastructure.*;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.*;

/** SQL owns attempts. A transport delivery is never permission to steal a live lease. */
@Service
public class IndexJobs {
    public record Lease(long jobId,int attemptNo,long attemptId,String runToken,long dispatchVersion,Long artifactId) {
        @Override public String toString(){return "IndexLease[job="+jobId+",attempt="+attemptNo+"]";}
    }
    public record Claim(Lease lease,boolean acknowledge) {}
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final TransactionTemplate tx;
    private final IndexRedisProperties properties;
    private final IndexManifestService manifests;
    private final IndexTargetService targets;
    public IndexJobs(JdbcTemplate db,ObjectMapper json,PlatformTransactionManager manager,IndexRedisProperties properties,IndexManifestService manifests,IndexTargetService targets){
        this.db=db;this.json=json;this.tx=new TransactionTemplate(manager);this.properties=properties;this.manifests=manifests;this.targets=targets;
    }
    private static long n(Map<String,Object> row,String key){return ((Number)row.get(key)).longValue();}
    private JsonNode parse(Object value){try{return json.readTree(value.toString());}catch(Exception e){throw new IllegalArgumentException("Invalid index ledger");}}
    private static boolean terminal(Object status){return Set.of("SUCCEEDED","CANCELLED","DEAD").contains(status);}
    private void handled(long job){db.update("UPDATE rag_index_dispatches SET state='HANDLED',publish_owner=NULL,lease_until=NULL WHERE job_id=?",job);}
    private void retire(long job,String token){db.update("UPDATE rag_index_artifacts a JOIN async_job_attempts t ON t.id=a.attempt_id SET a.status='DELETE_PENDING',a.error_code='LEASE_ENDED' WHERE a.job_id=? AND t.run_token=? AND a.status='STAGING'",job,token);}
    private boolean contextMatches(Map<String,Object> j,JsonNode p,JsonNode message){
        try{IndexExecutionContracts.fields(p,"contractVersion","namespace","jobType","generationId","configHash","targetId","targetEpoch","traceId");IndexExecutionContracts.integer(p,"contractVersion",2,2);IndexExecutionContracts.hash(p,"configHash");}catch(IllegalArgumentException invalid){return false;}
        if(!Objects.equals(j.get("job_type"),p.path("jobType").asText())||!properties.namespace().equals(p.path("namespace").asText()))return false;
        for(String k:List.of("namespace","jobType","generationId","targetId","targetEpoch","traceId"))if(!IndexManifest.canonical(p.get(k)).equals(IndexManifest.canonical(message.get(k))))return false;
        return true;
    }
    /** Only an authoritative due notification can request expensive preparation; never hold SQL locks while building. */
    public void prepare(JsonNode message,String configHash){
        if(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())throw new IllegalStateException("Preparation must be outside a transaction");
        if("REMOVE_INDEX".equals(message.path("jobType").asText()))return;
        var rows=db.queryForList("SELECT j.* FROM async_jobs j JOIN rag_index_dispatches d ON d.job_id=j.id WHERE j.id=? AND j.status IN ('QUEUED','RETRY_WAIT') AND j.available_at<=UTC_TIMESTAMP(3) AND d.id=? AND d.dispatch_version=? AND d.namespace=?",Long.parseLong(message.path("jobId").asText()),Long.parseLong(message.path("dispatchId").asText()),message.path("dispatchVersion").longValue(),properties.namespace());
        if(rows.isEmpty())return;var j=rows.get(0);var p=parse(j.get("payload"));if(!contextMatches(j,p,message)||!configHash.equals(p.path("configHash").asText()))return;
        long target=Long.parseLong(p.path("targetId").asText()),epoch=p.path("targetEpoch").longValue();
        if(db.queryForObject("SELECT COUNT(*) FROM rag_index_targets t JOIN rag_index_generations g ON g.id=t.generation_id WHERE t.id=? AND t.target_epoch=? AND t.generation_id=? AND t.revision_id=? AND t.desired_snapshot_id IS NULL AND t.state='DIRTY' AND g.config_hash=? AND g.status IN ('BUILDING','ACTIVE')",Long.class,target,epoch,Long.parseLong(p.path("generationId").asText()),j.get("revision_id"),configHash)==1)targets.prepare(target,epoch);
    }
    public Claim claim(JsonNode message,String streamId,String consumer,String configHash){
        IndexExecutionContracts.message(message);
        if(!streamId.matches("[0-9]{1,20}-[0-9]{1,20}")||!consumer.matches("[A-Za-z0-9_-]{1,64}")||!configHash.matches("[a-f0-9]{64}"))throw new IllegalArgumentException("Invalid delivery context");
        return tx.execute(s->{
            long id=Long.parseLong(message.path("jobId").asText()),version=message.path("dispatchVersion").longValue();
            var rows=db.queryForList("SELECT *,available_at<=UTC_TIMESTAMP(3) AS due FROM async_jobs WHERE id=? AND job_type IN ('VECTOR_INDEX','GRAPH_SYNC','REMOVE_INDEX') FOR UPDATE",id);
            if(rows.isEmpty())return new Claim(null,true);
            var j=rows.get(0);var p=parse(j.get("payload"));
            if(!contextMatches(j,p,message)||!configHash.equals(p.path("configHash").asText()))return new Claim(null,true);
            var slots=db.queryForList("SELECT * FROM rag_index_dispatches WHERE job_id=? FOR UPDATE",id);
            if(slots.isEmpty())return new Claim(null,false);
            var slot=slots.get(0);
            if(n(slot,"id")!=Long.parseLong(message.path("dispatchId").asText())||!properties.namespace().equals(slot.get("namespace")))return new Claim(null,true);
            if(version!=n(slot,"dispatch_version"))return new Claim(null,version<n(slot,"dispatch_version"));
            if(terminal(j.get("status"))){handled(id);return new Claim(null,true);}
            if("HANDLED".equals(slot.get("state")))return new Claim(null,false);
            // Expired RUNNING jobs are normalized by recover(), never by a PEL consumer.
            if("RUNNING".equals(j.get("status")))return new Claim(null,false);
            if(n(j,"due")!=1)return new Claim(null,false);
            var generations=db.queryForList("SELECT * FROM rag_index_generations WHERE id=? AND config_hash=? FOR UPDATE",Long.parseLong(p.path("generationId").asText()),configHash);
            if(generations.isEmpty())return new Claim(null,false);
            var g=generations.get(0);var cfg=parse(g.get("config"));
            if(!properties.namespace().equals(cfg.path("namespace").asText())||!configHash.equals(IndexManifest.hash(cfg)))return new Claim(null,false);
            boolean remove="REMOVE_INDEX".equals(j.get("job_type"));Map<String,Object> snapshot=null;
            if(!remove){
                var targets=db.queryForList("SELECT * FROM rag_index_targets WHERE id=? AND generation_id=? AND target_epoch=? AND revision_id=? FOR UPDATE",Long.parseLong(p.path("targetId").asText()),g.get("id"),p.path("targetEpoch").longValue(),j.get("revision_id"));
                if(targets.isEmpty()||!Set.of("BUILDING","ACTIVE").contains(g.get("status"))||"EXCLUDED".equals(targets.get(0).get("state"))){cancel(id);return new Claim(null,true);}
                var target=targets.get(0);if(target.get("desired_snapshot_id")==null)return new Claim(null,false);
                snapshot=db.queryForMap("SELECT * FROM rag_index_snapshots WHERE id=? AND target_id=? AND target_epoch=?",target.get("desired_snapshot_id"),target.get("id"),target.get("target_epoch"));
            }else if(db.queryForObject("SELECT COUNT(*) FROM rag_index_cleanup_items WHERE remove_job_id=?",Long.class,id)==0){cancel(id);return new Claim(null,true);}
            int attempt=(int)n(j,"attempt_count")+1;
            if(attempt>n(j,"max_attempts")){db.update("UPDATE async_jobs SET status='DEAD',state_version=state_version+1 WHERE id=?",id);handled(id);return new Claim(null,true);}
            String token=UUID.randomUUID().toString();
            db.update("UPDATE async_jobs SET status='RUNNING',attempt_count=?,run_token=?,lease_until=UTC_TIMESTAMP(3)+INTERVAL 90 SECOND,last_error=NULL,state_version=state_version+1 WHERE id=?",attempt,token,id);
            db.update("INSERT INTO async_job_attempts(job_id,attempt_no,run_token,started_at,status,dispatch_version,stream_message_id,consumer_name) VALUES(?,?,?,UTC_TIMESTAMP(3),'RUNNING',?,?,?)",id,attempt,token,version,streamId,consumer);
            long attemptId=db.queryForObject("SELECT id FROM async_job_attempts WHERE job_id=? AND run_token=?",Long.class,id,token);Long artifact=null;
            if(!remove){
                String channel="VECTOR_INDEX".equals(j.get("job_type"))?"VECTOR":"GRAPH";
                String storage=properties.namespace()+"/g"+g.get("id")+"/a"+UUID.randomUUID().toString().replace("-","")+"/"+channel;
                db.update("INSERT INTO rag_index_artifacts(generation_id,job_id,attempt_id,revision_id,channel,content_hash,expected_count,storage_key,snapshot_id,fact_hash,expected_counts) VALUES(?,?,?,?,?,?,?,?,?,?,?)",g.get("id"),id,attemptId,j.get("revision_id"),channel,snapshot.get("content_hash"),snapshot.get(channel.equals("VECTOR")?"expected_vector_count":"expected_graph_count"),storage,snapshot.get("id"),snapshot.get("fact_hash"),snapshot.get("graph_counts"));
                artifact=db.queryForObject("SELECT id FROM rag_index_artifacts WHERE attempt_id=?",Long.class,attemptId);
                var context=json.createObjectNode().put("contractVersion",2).put("jobId",Long.toString(id)).put("attemptNo",attempt).put("generation",g.get("generation").toString()).put("artifactId",Long.toString(artifact)).put("channel",channel).put("configHash",configHash);
                var candidate=new IndexManifestService.Candidate(n(j,"revision_id"),parse(snapshot.get("manifest")),List.of());
                var batches=manifests.batches(candidate,context);
                for(var batch:batches){var b=batch.value();db.update("INSERT INTO rag_index_batches(artifact_id,batch_no,batch_count,batch_hash) VALUES(?,?,?,?)",artifact,b.path("batchNo").intValue(),b.path("batchCount").intValue(),b.path("batchHash").asText());}
            }
            return new Claim(new Lease(id,attempt,attemptId,token,version,artifact),false);
        });
    }
    private void cancel(long job){db.update("UPDATE async_jobs SET status='CANCELLED',run_token=NULL,lease_until=NULL,state_version=state_version+1,last_error='INDEX_TARGET_STALE' WHERE id=?",job);handled(job);}
    public List<JsonNode> inventory(long artifact){
        var a=db.queryForMap("""
            SELECT a.*,s.manifest,g.config_hash,g.generation,t.attempt_no FROM rag_index_artifacts a
            JOIN rag_index_snapshots s ON s.id=a.snapshot_id JOIN rag_index_generations g ON g.id=a.generation_id
            JOIN async_job_attempts t ON t.id=a.attempt_id AND t.job_id=a.job_id WHERE a.id=?
            """,artifact);
        var context=json.createObjectNode().put("contractVersion",2).put("jobId",a.get("job_id").toString())
            .put("attemptNo",(int)n(a,"attempt_no")).put("generation",a.get("generation").toString())
            .put("artifactId",Long.toString(artifact)).put("channel",a.get("channel").toString()).put("configHash",a.get("config_hash").toString());
        var m=parse(a.get("manifest"));
        if(!IndexManifest.contentHash(m).equals(a.get("content_hash"))||!IndexManifest.factHash(m).equals(a.get("fact_hash")))throw new IllegalStateException("SNAPSHOT_INVALID");
        return manifests.batches(new IndexManifestService.Candidate(n(a,"revision_id"),m,List.of()),context)
            .stream().map(IndexExecutionContracts.Payload::value).toList();
    }
    // A separate, short-lived read capability. Never reuse an expired build token to authorize writes.
    public String inspectionToken(long job){
        var rows=db.queryForList("""
            SELECT LEFT(SHA2(CONCAT(t.run_token,':seal:',g.check_id),256),36)
            FROM rag_index_artifacts a JOIN async_job_attempts t ON t.id=a.attempt_id
            JOIN rag_index_generations g ON g.id=a.generation_id
            JOIN rag_index_targets x ON x.desired_snapshot_id=a.snapshot_id AND x.state='READY'
            WHERE a.job_id=? AND a.status='READY' AND a.id IN (x.graph_artifact_id,x.vector_artifact_id)
            AND g.check_state='RUNNING' AND g.check_lease_until>UTC_TIMESTAMP(3)
            AND JSON_UNQUOTE(JSON_EXTRACT(g.config,'$.namespace'))=?
            """,String.class,job,properties.namespace());
        return rows.size()==1?rows.get(0):null;
    }
    public boolean inspecting(long job,String token){
        return token!=null&&token.matches("[a-f0-9]{36}")&&token.equals(inspectionToken(job));
    }
    public boolean live(long job,String token){
        if(token==null||!token.matches("[a-f0-9-]{36}"))return false;
        return db.queryForObject("SELECT COUNT(*) FROM async_jobs j JOIN async_job_attempts a ON a.job_id=j.id AND a.run_token=j.run_token WHERE j.id=? AND j.job_type IN ('VECTOR_INDEX','GRAPH_SYNC','REMOVE_INDEX') AND j.status='RUNNING' AND BINARY j.run_token=BINARY ? AND j.lease_until>UTC_TIMESTAMP(3) AND a.status='RUNNING' AND a.started_at>UTC_TIMESTAMP(3)-INTERVAL 900 SECOND AND JSON_UNQUOTE(JSON_EXTRACT(j.payload,'$.namespace'))=? AND JSON_EXTRACT(j.payload,'$.contractVersion')=2",Long.class,job,token,properties.namespace())==1;
    }
    public boolean heartbeat(Lease lease){return db.update("UPDATE async_jobs j JOIN async_job_attempts a ON a.job_id=j.id AND a.run_token=j.run_token SET j.lease_until=LEAST(UTC_TIMESTAMP(3)+INTERVAL 90 SECOND,a.started_at+INTERVAL 900 SECOND) WHERE j.id=? AND BINARY j.run_token=BINARY ? AND a.id=? AND j.job_type IN ('VECTOR_INDEX','GRAPH_SYNC','REMOVE_INDEX') AND j.status='RUNNING' AND a.status='RUNNING' AND j.lease_until>UTC_TIMESTAMP(3) AND a.started_at>UTC_TIMESTAMP(3)-INTERVAL 900 SECOND AND JSON_UNQUOTE(JSON_EXTRACT(j.payload,'$.namespace'))=? AND JSON_EXTRACT(j.payload,'$.contractVersion')=2",lease.jobId(),lease.runToken(),lease.attemptId(),properties.namespace())==1;}
    public boolean retry(Lease lease){return tx.execute(s->{
        var rows=db.queryForList("SELECT * FROM async_jobs WHERE id=? FOR UPDATE",lease.jobId());
        if(rows.isEmpty()||!live(lease.jobId(),lease.runToken()))return false;
        return end(rows.get(0),lease.runToken(),"FAILED");
    });}
    private boolean end(Map<String,Object> j,String token,String attemptState){
        long job=n(j,"id");boolean dead=n(j,"attempt_count")>=n(j,"max_attempts");
        db.update("UPDATE async_job_attempts SET status=?,finished_at=UTC_TIMESTAMP(3),error_message='INDEX_EXECUTION_INTERRUPTED' WHERE job_id=? AND run_token=? AND status='RUNNING'",attemptState,job,token);
        retire(job,token);
        db.update("UPDATE async_jobs SET status=?,run_token=NULL,lease_until=NULL,available_at=UTC_TIMESTAMP(3)+INTERVAL 30 SECOND,last_error='INDEX_EXECUTION_INTERRUPTED',state_version=state_version+1 WHERE id=?",dead?"DEAD":"RETRY_WAIT",job);
        if(dead)handled(job);else db.update("UPDATE rag_index_dispatches SET state='WAITING',dispatch_version=dispatch_version+1,next_publish_at=UTC_TIMESTAMP(3)+INTERVAL 30 SECOND,publish_owner=NULL,lease_until=NULL,publish_failures=0,error_code=NULL WHERE job_id=?",job);
        return true;
    }
    /** Maintenance changes durable intent only; it never executes or acquires a business attempt. */
    public int recover(){return tx.execute(s->{
        var rows=db.queryForList("SELECT j.* FROM async_jobs j WHERE j.job_type IN ('VECTOR_INDEX','GRAPH_SYNC','REMOVE_INDEX') AND j.status='RUNNING' AND JSON_UNQUOTE(JSON_EXTRACT(j.payload,'$.namespace'))=? AND JSON_EXTRACT(j.payload,'$.contractVersion')=2 AND (j.lease_until<=UTC_TIMESTAMP(3) OR EXISTS(SELECT 1 FROM async_job_attempts a WHERE a.job_id=j.id AND a.run_token=j.run_token AND a.started_at<=UTC_TIMESTAMP(3)-INTERVAL 900 SECOND)) ORDER BY j.id LIMIT 50 FOR UPDATE SKIP LOCKED",properties.namespace());
        for(var j:rows)end(j,(String)j.get("run_token"),"EXPIRED");return rows.size();
    });}
    public boolean acknowledge(long job,long version){
        var rows=db.queryForList("SELECT j.status,d.dispatch_version FROM async_jobs j JOIN rag_index_dispatches d ON d.job_id=j.id WHERE j.id=? AND d.namespace=?",job,properties.namespace());
        if(rows.isEmpty())return false;var row=rows.get(0);
        return terminal(row.get("status"))||n(row,"dispatch_version")>version&&"RETRY_WAIT".equals(row.get("status"));
    }
}
