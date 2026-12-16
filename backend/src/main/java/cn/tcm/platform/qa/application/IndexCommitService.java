package cn.tcm.platform.qa.application;

import cn.tcm.platform.qa.domain.*;
import cn.tcm.platform.qa.infrastructure.*;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.util.*;
import static cn.tcm.platform.qa.application.IndexManifestService.num;
import static cn.tcm.platform.qa.domain.IndexExecutionContracts.*;

@Service
public class IndexCommitService {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final IndexJobs jobs;
    private final IndexRepository ledger;
    private final IndexReadFence fence;
    public IndexCommitService(JdbcTemplate db,ObjectMapper json,IndexJobs jobs,IndexRepository ledger,IndexReadFence fence){
        this.db=db;this.json=json;this.jobs=jobs;this.ledger=ledger;this.fence=fence;
    }
    private static void check(boolean ok){if(!ok)throw new IllegalStateException("INDEX_COMMIT_CONFLICT");}
    private void lock(IndexJobs.Lease l){
        var job=db.queryForMap("SELECT * FROM async_jobs WHERE id=? FOR UPDATE",l.jobId());
        check(l.runToken().equals(job.get("run_token"))&&jobs.live(l.jobId(),l.runToken()));
        check(db.queryForList("SELECT id FROM rag_index_dispatches WHERE job_id=? AND dispatch_version=? FOR UPDATE",l.jobId(),l.dispatchVersion()).size()==1);
        check(db.queryForList("SELECT id FROM async_job_attempts WHERE id=? AND job_id=? AND attempt_no=? AND run_token=? FOR UPDATE",l.attemptId(),l.jobId(),l.attemptNo(),l.runToken()).size()==1);
    }
    private void finish(IndexJobs.Lease l){
        check(jobs.live(l.jobId(),l.runToken()));
        check(db.update("UPDATE async_jobs SET status='SUCCEEDED',run_token=NULL,lease_until=NULL,last_error=NULL,state_version=state_version+1 WHERE id=? AND run_token=? AND lease_until>UTC_TIMESTAMP(3)",l.jobId(),l.runToken())==1);
        check(db.update("UPDATE async_job_attempts SET status='SUCCEEDED',finished_at=UTC_TIMESTAMP(3) WHERE id=? AND status='RUNNING'",l.attemptId())==1);
        db.update("UPDATE rag_index_dispatches SET state='HANDLED',publish_owner=NULL,lease_until=NULL WHERE job_id=?",l.jobId());
    }
    static int batchSize(JsonNode b){
        if("VECTOR".equals(b.path("channel").asText()))return b.path("chunks").size();
        var ids=new HashSet<String>();for(var c:b.path("chunks"))ids.add(c.path("evidenceId").asText());
        return ids.size()+b.path("facts").size()+b.path("nodes").size();
    }
    @Transactional
    public void batch(IndexJobs.Lease l,JsonNode expected,JsonNode receipt){
        batchReceipt(receipt);requireContext(receipt,expected);
        check(l.artifactId().toString().equals(receipt.path("artifactId").asText())&&receipt.path("jobId").asLong()==l.jobId()
            &&receipt.path("attemptNo").asInt()==l.attemptNo()&&expected.path("batchNo").equals(receipt.get("batchNo"))
            &&expected.path("batchHash").equals(receipt.get("batchHash"))&&batchSize(expected)==receipt.path("actualCount").asInt());
        if("GRAPH".equals(expected.path("channel").asText()))check(receipt.get("resultDigest").equals(expected.get("batchHash")));
        lock(l);
        check(db.queryForList("SELECT id FROM rag_index_artifacts WHERE id=? AND attempt_id=? AND status='STAGING' FOR UPDATE",l.artifactId(),l.attemptId()).size()==1);
        ledger.verifyBatch(l.artifactId(),receipt.get("batchNo").asInt(),receipt.get("batchHash").asText(),batchSize(expected),receipt.get("resultDigest").asText());
        db.update("UPDATE async_jobs SET state_version=state_version+1 WHERE id=?",l.jobId());
    }
    void verify(long artifact,JsonNode r,List<JsonNode> inventory){
        indexReceipt(r);requireContext(r,inventory.get(0));
        var rows=db.queryForList("SELECT * FROM rag_index_batches WHERE artifact_id=? ORDER BY batch_no",artifact);
        check(rows.size()==inventory.size()&&r.path("batchCount").asInt()==rows.size());
        var root=json.createArrayNode();
        for(int i=0;i<rows.size();i++){
            var row=rows.get(i);var expected=inventory.get(i);
            check("VERIFIED".equals(row.get("state"))&&num(row,"batch_no")==i+1&&num(row,"batch_count")==rows.size()
                &&expected.path("batchHash").asText().equals(row.get("batch_hash"))&&num(row,"actual_count")==batchSize(expected));
            root.addObject().put("batchNo",i+1).put("batchHash",row.get("batch_hash").toString())
                .put("actualCount",batchSize(expected)).put("resultDigest",row.get("result_digest").toString());
        }
        check(IndexManifest.hash(root).equals(r.path("resultDigest").asText()));
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void commit(IndexJobs.Lease l,JsonNode r){
        var a=db.queryForMap("""
            SELECT a.*,s.target_id,s.target_epoch,s.expected_vector_count,s.expected_graph_count,s.graph_counts
            FROM rag_index_artifacts a JOIN rag_index_snapshots s ON s.id=a.snapshot_id
            WHERE a.id=? AND a.job_id=? AND a.attempt_id=? AND a.content_hash=s.content_hash AND a.fact_hash=s.fact_hash
            """,l.artifactId(),l.jobId(),l.attemptId());
        long snapshot=num(a,"snapshot_id"),target=num(a,"target_id");
        fence.requireSnapshot(snapshot,true);
        var t=db.queryForMap("SELECT * FROM rag_index_targets WHERE id=? AND target_epoch=? AND desired_snapshot_id=? AND generation_id=? AND revision_id=? AND state<>'EXCLUDED' FOR UPDATE",target,a.get("target_epoch"),snapshot,a.get("generation_id"),a.get("revision_id"));
        lock(l);
        check(db.queryForList("SELECT id FROM rag_index_artifacts WHERE id=? AND status='STAGING' FOR UPDATE",l.artifactId()).size()==1);
        var g=db.queryForMap("SELECT * FROM rag_index_generations WHERE id=? AND status IN ('BUILDING','ACTIVE') FOR UPDATE",a.get("generation_id"));
        var cfg=fence.parse(g.get("config"));boolean vector="VECTOR".equals(a.get("channel"));
        check(IndexManifest.hash(cfg).equals(g.get("config_hash")));
        if(vector)check(cfg.get("embeddingModel").equals(r.get("model"))&&cfg.get("embeddingDimensions").asInt()==r.path("dimensions").asInt());
        else check(IndexManifest.canonical(fence.parse(a.get("graph_counts"))).equals(IndexManifest.canonical(r.get("counts"))));
        check(num(a,"expected_count")==num(a,vector?"expected_vector_count":"expected_graph_count"));
        check(IndexArtifactPolicy.canCommit(l.runToken(),db.queryForObject("SELECT run_token FROM async_jobs WHERE id=?",String.class,l.jobId()),
            jobs.live(l.jobId(),l.runToken()),r.path("configHash").asText(),g.get("config_hash").toString(),(int)num(a,"expected_count"),
            r.path("actualCount").asInt(),a.get("content_hash").toString(),r.path("contentHash").asText()));
        verify(l.artifactId(),r,jobs.inventory(l.artifactId()));
        String pointer=vector?"vector_artifact_id":"graph_artifact_id";
        check(t.get(pointer)==null);
        var other=t.get(vector?"graph_artifact_id":"vector_artifact_id");
        if(other!=null)check(db.queryForList("SELECT id FROM rag_index_artifacts WHERE id=? AND snapshot_id=? AND generation_id=? AND status='READY' AND channel=? AND content_hash=? AND fact_hash=?",other,snapshot,g.get("id"),vector?"GRAPH":"VECTOR",a.get("content_hash"),a.get("fact_hash")).size()==1);
        check(db.update("UPDATE rag_index_artifacts SET status='READY',actual_count=?,actual_counts=?,result_digest=? WHERE id=? AND status='STAGING'",r.get("actualCount").asInt(),r.get("counts").toString(),r.get("resultDigest").asText(),l.artifactId())==1);
        db.update("UPDATE rag_index_targets SET "+pointer+"=?,state=?,last_error=NULL,lock_version=lock_version+1 WHERE id=?",l.artifactId(),other==null?"BUILDING":"READY",target);
        db.update("UPDATE rag_index_generations SET build_epoch=build_epoch+1 WHERE id=?",g.get("id"));
        finish(l);
    }
    @Transactional
    public boolean removed(IndexJobs.Lease l,JsonNode request,JsonNode receipt){
        remove(request);removalReceipt(receipt);lock(l);
        check(l.artifactId()==null&&request.path("jobId").asLong()==l.jobId()&&request.path("attemptNo").asInt()==l.attemptNo());
        check(db.queryForObject("""
            SELECT COUNT(*) FROM async_jobs j JOIN rag_index_generations g ON g.id=JSON_UNQUOTE(JSON_EXTRACT(j.payload,'$.generationId'))
            WHERE j.id=? AND j.job_type='REMOVE_INDEX' AND g.generation=? AND g.config_hash=?
            """,Long.class,l.jobId(),request.path("generation").asText(),request.path("configHash").asText())==1);
        for(String k:List.of("jobId","attemptNo","generation","configHash"))check(request.path(k).equals(receipt.get(k)));
        var pending=new HashSet<>(db.queryForList("SELECT artifact_id FROM rag_index_cleanup_items WHERE remove_job_id=? AND status<>'DELETED' FOR UPDATE",Long.class,l.jobId()));
        var requested=new HashSet<Long>();
        for(var id:request.path("artifactIds"))requested.add(id.asLong());
        check(requested.equals(pending));
        boolean complete=true;
        for(var item:receipt.path("items")){
            long id=item.path("artifactId").asLong();check(pending.remove(id));
            boolean ok=!"ERROR".equals(item.path("status").asText());
            complete&=ok;
            check(db.update("UPDATE rag_index_artifacts SET status=?,updated_at=UTC_TIMESTAMP(3) WHERE id=? AND status IN ('DELETE_PENDING','DELETED','RETIRED','FAILED','REJECTED') AND NOT EXISTS(SELECT 1 FROM rag_index_targets WHERE vector_artifact_id=? OR graph_artifact_id=?)",ok?"DELETED":"DELETE_PENDING",id,id,id)==1);
            db.update("UPDATE rag_index_cleanup_items SET status=?,error_code=? WHERE remove_job_id=? AND artifact_id=?",ok?"DELETED":"ERROR",item.path("errorCode").asText(null),l.jobId(),id);
        }
        check(pending.isEmpty());
        if(complete)finish(l);else db.update("UPDATE async_jobs SET state_version=state_version+1 WHERE id=?",l.jobId());
        return complete;
    }
}
