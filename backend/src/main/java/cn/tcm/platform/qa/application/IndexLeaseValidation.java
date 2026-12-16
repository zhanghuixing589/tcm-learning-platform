package cn.tcm.platform.qa.application;

import cn.tcm.platform.qa.domain.*;
import cn.tcm.platform.common.ApiException;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

/** Read-only authorization. This API cannot publish receipts or make an artifact READY. */
@Service
public class IndexLeaseValidation {
    private final JdbcTemplate db;private final ObjectMapper json;private final IndexJobs jobs;
    private final IndexReadFence fence;
    public IndexLeaseValidation(JdbcTemplate db,ObjectMapper json,IndexJobs jobs,IndexReadFence fence){
        this.db=db;this.json=json;this.jobs=jobs;this.fence=fence;
    }
    private void requireEligible(long snapshot){
        try{fence.requireSnapshot(snapshot,false);}
        catch(IllegalStateException revoked){throw ApiException.missing();}
    }
    private JsonNode parse(Object value){try{return json.readTree(value.toString());}catch(Exception e){throw ApiException.conflict("Index ledger invalid");}}
    @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public JsonNode validate(long job,String token,JsonNode input){
        if(!jobs.live(job,token)){
            if(!jobs.inspecting(job,token)||!"seal".equals(input.path("operation").asText()))throw ApiException.missing();
            ObjectNode seal=input.deepCopy();seal.remove("operation");IndexExecutionContracts.seal(seal);
            long id=Long.parseLong(seal.path("artifactId").asText());
            var keys=db.queryForList("SELECT storage_key,snapshot_id FROM rag_index_artifacts WHERE job_id=? AND id=? AND status='READY'",job,id);
            if(keys.isEmpty())throw ApiException.missing();
            requireEligible(((Number)keys.get(0).get("snapshot_id")).longValue());
            var inventory=jobs.inventory(id);IndexExecutionContracts.requireContext(seal,inventory.get(0));
            if(!jobs.inspecting(job,token))throw ApiException.missing();
            return seal.put("storageKey",keys.get(0).get("storage_key").toString()).set("expectedBatches",json.valueToTree(inventory));
        }
        String operation=IndexExecutionContracts.string(input,"operation","upsert|seal|remove");
        ObjectNode request=input.deepCopy();request.remove("operation");
        if(operation.equals("remove"))IndexExecutionContracts.remove(request);else if(operation.equals("seal"))IndexExecutionContracts.seal(request);else {
            ObjectNode seal=request.deepCopy();seal.remove(List.of("batchNo","batchHash"));IndexExecutionContracts.seal(seal);
            IndexExecutionContracts.integer(request,"batchNo",1,request.path("batchCount").longValue());IndexExecutionContracts.hash(request,"batchHash");
        }
        if(!Long.toString(job).equals(request.path("jobId").asText()))throw ApiException.missing();
        var rows=db.queryForList("SELECT j.*,a.attempt_no FROM async_jobs j JOIN async_job_attempts a ON a.job_id=j.id AND a.run_token=j.run_token WHERE j.id=?",job);
        if(rows.isEmpty())throw ApiException.missing();var j=rows.get(0);var payload=parse(j.get("payload"));
        var generation=db.queryForMap("SELECT * FROM rag_index_generations WHERE id=?",Long.parseLong(payload.path("generationId").asText()));
        if(!request.path("generation").asText().equals(generation.get("generation"))||!request.path("configHash").asText().equals(generation.get("config_hash"))||request.path("attemptNo").longValue()!=((Number)j.get("attempt_no")).longValue())throw ApiException.missing();
        if(operation.equals("remove")){
            if(!"REMOVE_INDEX".equals(j.get("job_type")))throw ApiException.missing();
            var ids=db.queryForList("SELECT artifact_id FROM rag_index_cleanup_items WHERE remove_job_id=? AND status<>'DELETED' ORDER BY artifact_id",Long.class,job);
            var requested=new TreeSet<Long>();for(var id:request.path("artifactIds"))requested.add(Long.parseLong(id.asText()));
            if(!new TreeSet<>(ids).equals(requested))throw ApiException.missing();
            var result=request.deepCopy();var items=result.putArray("items");
            for(long id:ids){var artifacts=db.queryForList("SELECT * FROM rag_index_artifacts a WHERE a.id=? AND a.generation_id=? AND a.status IN ('DELETE_PENDING','RETIRED','REJECTED','FAILED','DELETED') AND NOT EXISTS(SELECT 1 FROM rag_index_targets t WHERE t.vector_artifact_id=a.id OR t.graph_artifact_id=a.id)",id,generation.get("id"));
                if(artifacts.isEmpty())throw ApiException.missing();var a=artifacts.get(0);items.addObject().put("artifactId",Long.toString(id)).put("storageKey",a.get("storage_key").toString()).put("channel",a.get("channel").toString());}
            if(!jobs.live(job,token))throw ApiException.missing();return result;
        }
        if("REMOVE_INDEX".equals(j.get("job_type")))throw ApiException.missing();
        var artifacts=db.queryForList("SELECT a.* FROM rag_index_artifacts a JOIN async_job_attempts t ON t.id=a.attempt_id JOIN rag_index_targets target ON target.desired_snapshot_id=a.snapshot_id WHERE a.id=? AND a.job_id=? AND BINARY t.run_token=BINARY ? AND a.status='STAGING' AND target.id=? AND target.target_epoch=? AND target.state<>'EXCLUDED' AND target.generation_id=a.generation_id",Long.parseLong(request.path("artifactId").asText()),job,token,Long.parseLong(payload.path("targetId").asText()),payload.path("targetEpoch").longValue());
        if(artifacts.isEmpty()||!Set.of("BUILDING","ACTIVE").contains(generation.get("status")))throw ApiException.missing();
        var a=artifacts.get(0);
        requireEligible(((Number)a.get("snapshot_id")).longValue());
        var batches=db.queryForList("SELECT * FROM rag_index_batches WHERE artifact_id=? ORDER BY batch_no",a.get("id"));
        ObjectNode authorized=json.createObjectNode().put("contractVersion",2).put("jobId",Long.toString(job)).put("attemptNo",((Number)j.get("attempt_no")).intValue()).put("generation",generation.get("generation").toString()).put("artifactId",a.get("id").toString()).put("channel",a.get("channel").toString()).put("configHash",generation.get("config_hash").toString()).put("contentHash",a.get("content_hash").toString()).put("factHash",a.get("fact_hash").toString()).put("batchCount",batches.size());
        try{IndexExecutionContracts.requireContext(request,authorized);}catch(IllegalArgumentException e){throw ApiException.conflict("Index context changed");}
        if(operation.equals("upsert")){
            int no=request.path("batchNo").intValue();
            if(no>batches.size()||!request.path("batchHash").asText().equals(batches.get(no-1).get("batch_hash")))throw ApiException.conflict("Index batch changed");
            authorized.put("batchNo",no).put("batchHash",batches.get(no-1).get("batch_hash").toString());
        }
        if(operation.equals("seal"))authorized.set("expectedBatches",json.valueToTree(jobs.inventory(((Number)a.get("id")).longValue())));
        authorized.put("storageKey",a.get("storage_key").toString());
        if(!jobs.live(job,token))throw ApiException.missing();return authorized;
    }
}
