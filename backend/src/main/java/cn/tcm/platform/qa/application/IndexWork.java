package cn.tcm.platform.qa.application;

import cn.tcm.platform.qa.infrastructure.*;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.util.*;

@Service
public class IndexWork implements IndexScheduler.Work {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final IndexJobs jobs;
    private final IndexClient client;
    private final IndexCommitService commits;
    public IndexWork(JdbcTemplate db,ObjectMapper json,IndexJobs jobs,IndexClient client,IndexCommitService commits){
        this.db=db;this.json=json;this.jobs=jobs;this.client=client;this.commits=commits;
    }
    private static ObjectNode seal(JsonNode batch){
        ObjectNode seal=batch.deepCopy();seal.remove(List.of("batchNo","batchHash","chunks","nodes","facts"));return seal;
    }
    public void execute(IndexJobs.Lease l){
        if(l.artifactId()==null){
            var g=db.queryForMap("SELECT g.* FROM async_jobs j JOIN rag_index_generations g ON g.id=JSON_UNQUOTE(JSON_EXTRACT(j.payload,'$.generationId')) WHERE j.id=? AND j.job_type='REMOVE_INDEX'",l.jobId());
            var body=json.createObjectNode().put("contractVersion",2).put("jobId",Long.toString(l.jobId())).put("attemptNo",l.attemptNo())
                .put("generation",g.get("generation").toString()).put("configHash",g.get("config_hash").toString());
            var ids=body.putArray("artifactIds");
            db.queryForList("SELECT artifact_id FROM rag_index_cleanup_items WHERE remove_job_id=? AND status<>'DELETED' ORDER BY artifact_id",Long.class,l.jobId()).forEach(id->ids.add(id.toString()));
            if(!commits.removed(l,body,client.call("remove",body,l.runToken())))throw new IllegalStateException("INDEX_DELETE_PARTIAL");
            return;
        }
        var inventory=jobs.inventory(l.artifactId());
        for(var batch:inventory){
            if(!jobs.live(l.jobId(),l.runToken()))throw new IllegalStateException("INDEX_EXPIRED");
            commits.batch(l,batch,client.call("upsert",batch,l.runToken()));
        }
        commits.commit(l,client.call("seal",seal(inventory.get(0)),l.runToken()));
    }
    public void inspect(long artifact){
        var inventory=jobs.inventory(artifact);
        var request=seal(inventory.get(0));
        String token=Objects.requireNonNull(jobs.inspectionToken(request.path("jobId").asLong()));
        var result=client.call("seal",request,token);
        commits.verify(artifact,result,inventory);
        var row=db.queryForMap("SELECT * FROM rag_index_artifacts WHERE id=? AND status='READY'",artifact);
        if(!result.path("resultDigest").asText().equals(row.get("result_digest"))||result.path("actualCount").asInt()!=((Number)row.get("expected_count")).intValue())
            throw new IllegalStateException("INDEX_INSPECTION_FAILED");
    }
}
