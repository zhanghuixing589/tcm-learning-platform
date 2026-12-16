package cn.tcm.platform.qa;

import cn.tcm.platform.qa.application.*;
import cn.tcm.platform.qa.domain.*;
import cn.tcm.platform.qa.infrastructure.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import java.time.Instant;
import java.util.List;
import static org.assertj.core.api.Assertions.*;

class IndexCommitIntegrationTest extends IndexBusinessFixture {
    @Autowired IndexJobs jobs;
    @Autowired IndexOutbox outbox;
    @Autowired IndexCommitService commits;
    @Autowired IndexReadFence fence;
    @Autowired IndexLeaseValidation validation;
    String hash;
    @BeforeEach void setupIndex()throws Exception{
        generation();targets.commit(target,1,manifests.prepare(REVISION));
        hash=db.queryForObject("SELECT config_hash FROM rag_index_generations WHERE id=?",String.class,generation);
    }
    IndexJobs.Lease claim(String type)throws Exception{
        long job=outbox.enqueueBuild(type,target,1,Instant.now().minusSeconds(1));
        var p=(ObjectNode)json.readTree(db.queryForObject("SELECT payload FROM async_jobs WHERE id=?",String.class,job));
        p.remove(List.of("contractVersion","configHash"));
        var slot=db.queryForMap("SELECT * FROM rag_index_dispatches WHERE job_id=?",job);
        p.put("schemaVersion",1).put("jobId",Long.toString(job)).put("dispatchId",slot.get("id").toString()).put("dispatchVersion",((Number)slot.get("dispatch_version")).longValue());
        return jobs.claim(p,"1-0","commit_test",hash).lease();
    }
    ObjectNode verified(IndexJobs.Lease l){
        var b=jobs.inventory(l.artifactId()).get(0);
        boolean vector="VECTOR".equals(b.path("channel").asText());
        ObjectNode r=b.deepCopy();r.remove(List.of("chunks","nodes","facts"));
        r.put("actualCount",vector?1:2).put("resultDigest",r.path("batchHash").asText());
        commits.batch(l,b,r);
        var root=json.createArrayNode();root.addObject().put("batchNo",1).put("batchHash",r.path("batchHash").asText()).put("actualCount",vector?1:2).put("resultDigest",r.path("batchHash").asText());
        r.remove(List.of("batchNo","batchHash"));r.put("resultDigest",IndexManifest.hash(root));
        if(vector)r.put("model","synthetic").put("dimensions",1024).putObject("counts");
        else r.putNull("model").putNull("dimensions").putObject("counts").put("knowledgeNodes",1).put("evidenceNodes",1).put("factNodes",0).put("sourceEdges",0).put("targetEdges",0).put("hasEvidenceEdges",0);
        return r;
    }
    @Test void onlyCurrentPairIsReadable()throws Exception{
        var v=claim("VECTOR_INDEX");commits.commit(v,verified(v));
        assertThat(fence.canRead(v.artifactId(),hash)).isFalse();
        var g=claim("GRAPH_SYNC");commits.commit(g,verified(g));
        assertThat(scalar("SELECT COUNT(*) FROM rag_index_targets WHERE id=? AND state='READY'",target)).isOne();
        db.update("UPDATE rag_index_generations SET status='ACTIVE' WHERE id=?",generation);
        db.update("UPDATE rag_index_head SET active_generation_id=? WHERE id=1",generation);
        assertThat(fence.canRead(v.artifactId(),hash)).isTrue();
        assertThat(fence.canRead(g.artifactId(),hash)).isTrue();
        db.update("UPDATE source_documents SET rag_use_allowed=0 WHERE id=?",DOCUMENT);
        assertThat(fence.canRead(v.artifactId(),hash)).isFalse();
    }
    @Test void differentSnapshotsOrDeletedGraphCannotPassEvenWithMatchingHashes()throws Exception{
        var v=claim("VECTOR_INDEX");commits.commit(v,verified(v));
        var g=claim("GRAPH_SYNC");commits.commit(g,verified(g));
        db.update("UPDATE rag_index_generations SET status='ACTIVE' WHERE id=?",generation);
        db.update("UPDATE rag_index_head SET active_generation_id=? WHERE id=1",generation);
        assertThat(fence.canRead(v.artifactId(),hash)).isTrue();
        db.update("""
            INSERT INTO rag_index_snapshots(target_id,target_epoch,content_hash,fact_hash,manifest,
                expected_vector_count,expected_graph_count,graph_counts)
            SELECT target_id,target_epoch+1,content_hash,fact_hash,manifest,expected_vector_count,
                expected_graph_count,graph_counts FROM rag_index_snapshots WHERE target_id=? AND target_epoch=1
            """,target);
        db.update("UPDATE rag_index_artifacts SET snapshot_id=(SELECT id FROM rag_index_snapshots WHERE target_id=? AND target_epoch=2) WHERE id=?",target,g.artifactId());
        assertThat(fence.canRead(v.artifactId(),hash)).isFalse();
        assertThat(fence.canRead(g.artifactId(),hash)).isFalse();
        db.update("UPDATE rag_index_artifacts SET snapshot_id=(SELECT desired_snapshot_id FROM rag_index_targets WHERE id=?),status='DELETED' WHERE id=?",target,g.artifactId());
        assertThat(fence.canRead(v.artifactId(),hash)).isFalse();
    }
    @Test void rollbackRequiresBothCheckedPointersToSurvive()throws Exception{
        var v=claim("VECTOR_INDEX");commits.commit(v,verified(v));
        var g=claim("GRAPH_SYNC");commits.commit(g,verified(g));
        var client=org.mockito.Mockito.mock(IndexClient.class);
        org.mockito.Mockito.when(client.config()).thenReturn(json.readTree(db.queryForObject("SELECT config FROM rag_index_generations WHERE id=?",String.class,generation)));
        var service=new IndexGenerationService(db,manager,json,client,ledger,outbox,fence,
            org.mockito.Mockito.mock(IndexWork.class),cache,props);
        db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,rp.role_id FROM sys_role_permissions rp JOIN sys_permissions p ON p.id=rp.permission_id WHERE p.code='system:job:manage' LIMIT 1",OWNER);
        db.update("UPDATE rag_index_generations SET status='RETIRED' WHERE id=?",generation);
        var input=json.createObjectNode().put("requestKey",java.util.UUID.randomUUID().toString()).put("expectedHeadVersion",0).put("reason","rollback test");
        var check=service.change(OWNER,"CHECK",generation,input);
        service.check(generation);
        var detail=(ObjectNode)service.detail(OWNER,generation);
        assertThat(detail.path("checkState").asText()).isEqualTo("PASSED");
        input.put("requestKey",java.util.UUID.randomUUID().toString()).put("checkId",check.path("checkId").asText()).put("expectedManifestHash",detail.path("manifestHash").asText());
        db.update("UPDATE rag_index_artifacts SET status='DELETED' WHERE id=?",g.artifactId());
        assertThatThrownBy(()->service.change(OWNER,"ACTIVATE",generation,input)).isInstanceOf(cn.tcm.platform.common.ApiException.class);
        assertThat(scalar("SELECT lock_version FROM rag_index_head WHERE id=1")).isZero();
    }
    @Autowired IndexSummaryCache cache;
    @Autowired IndexRedisProperties props;
    @Test void refusesBadRoot()throws Exception{
        var l=claim("VECTOR_INDEX");var r=verified(l).put("resultDigest","0".repeat(64));
        assertThatThrownBy(()->commits.commit(l,r)).isInstanceOf(IllegalStateException.class);
    }
    @Test void expiredAttemptCannotReplaceNext()throws Exception{
        var old=claim("VECTOR_INDEX");var r=verified(old);
        jobs.retry(old);db.update("UPDATE async_jobs SET available_at=UTC_TIMESTAMP(3) WHERE id=?",old.jobId());
        var next=claim("VECTOR_INDEX");var receipt=verified(next);commits.commit(next,receipt);
        // Simulate a lost response after the SQL transaction and a second delivery.
        assertThat(jobs.acknowledge(next.jobId(),next.dispatchVersion())).isTrue();
        assertThatThrownBy(()->commits.commit(next,receipt)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(()->commits.commit(old,r)).isInstanceOf(IllegalStateException.class);
        assertThat(scalar("SELECT vector_artifact_id FROM rag_index_targets WHERE id=?",target)).isEqualTo(next.artifactId());
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"upsert","seal"})
    void revokedBeforeCallbackDoesNotExposeStorage(String operation)throws Exception{
        var l=claim("VECTOR_INDEX");
        ObjectNode request=jobs.inventory(l.artifactId()).get(0).deepCopy();
        request.remove(List.of("chunks","nodes","facts"));
        if(operation.equals("seal")){
            verified(l);
            request.remove(List.of("batchNo","batchHash"));
        }
        request.put("operation",operation);
        assertThat(validation.validate(l.jobId(),l.runToken(),request).has("storageKey")).isTrue();
        db.update("UPDATE source_documents SET rag_use_allowed=0 WHERE id=?",DOCUMENT);
        assertThatThrownBy(()->validation.validate(l.jobId(),l.runToken(),request))
            .isInstanceOf(cn.tcm.platform.common.ApiException.class);
    }
    @Test void revokedBeforeCommit()throws Exception{
        var l=claim("VECTOR_INDEX");var r=verified(l);
        db.update("UPDATE source_documents SET rag_use_allowed=0 WHERE id=?",DOCUMENT);
        assertThatThrownBy(()->commits.commit(l,r)).isInstanceOf(IllegalStateException.class);
    }

    @Test void partialCleanupResumesOnlyFailedArtifact()throws Exception{
        var a=claim("VECTOR_INDEX");var b=claim("GRAPH_SYNC");
        jobs.retry(a);jobs.retry(b);
        long id=outbox.enqueueRemoval(generation,"partial",0,Instant.now().minusSeconds(1));
        ledger.freezeCleanup(id,List.of(a.artifactId(),b.artifactId()));
        var message=(ObjectNode)json.readTree(db.queryForObject("SELECT payload FROM async_jobs WHERE id=?",String.class,id));
        message.remove(List.of("contractVersion","configHash"));
        var slot=db.queryForMap("SELECT * FROM rag_index_dispatches WHERE job_id=?",id);
        message.put("schemaVersion",1).put("jobId",Long.toString(id)).put("dispatchId",slot.get("id").toString()).put("dispatchVersion",1);
        var first=jobs.claim(message,"2-0","cleanup_test",hash).lease();
        var request=json.createObjectNode().put("contractVersion",2).put("jobId",Long.toString(id)).put("attemptNo",1)
            .put("generation",db.queryForObject("SELECT generation FROM rag_index_generations WHERE id=?",String.class,generation)).put("configHash",hash);
        var receipt=request.deepCopy();
        var items=receipt.putArray("items");
        items.addObject().put("artifactId",a.artifactId().toString()).put("status","ABSENT").putNull("errorCode");
        items.addObject().put("artifactId",b.artifactId().toString()).put("status","ERROR").put("errorCode","STORE_UNAVAILABLE");
        request.putArray("artifactIds").add(a.artifactId().toString()).add(b.artifactId().toString());
        assertThat(commits.removed(first,request,receipt)).isFalse();
        assertThat(jobs.retry(first)).isTrue();
        db.update("UPDATE async_jobs SET available_at=UTC_TIMESTAMP(3) WHERE id=?",id);
        var next=jobs.claim(message.put("dispatchVersion",2),"3-0","cleanup_test",hash).lease();
        request.put("attemptNo",2).putArray("artifactIds").add(b.artifactId().toString());
        var authorized=validation.validate(id,next.runToken(),request.deepCopy().put("operation","remove"));
        assertThat(authorized.path("items").size()).isOne();
        receipt.put("attemptNo",2).putArray("items").addObject().put("artifactId",b.artifactId().toString()).put("status","DELETED").putNull("errorCode");
        assertThat(commits.removed(next,request,receipt)).isTrue();
        assertThat(scalar("SELECT COUNT(*) FROM rag_index_cleanup_items WHERE remove_job_id=? AND status='DELETED'",id)).isEqualTo(2);
        db.update("UPDATE rag_index_artifacts SET updated_at=UTC_TIMESTAMP(3)-INTERVAL 25 HOUR WHERE id=?",a.artifactId());
        var maintenance=new IndexMaintenance(null,outbox,ledger,manager,db,new IndexRedisProperties(false,false,"q1-batch-three",null,null));
        maintenance.sweep();
        maintenance.sweep();
        assertThat(scalar("SELECT COUNT(*) FROM rag_index_cleanup_items WHERE artifact_id=?",a.artifactId())).isEqualTo(2);
        assertThat(scalar("SELECT COUNT(*) FROM rag_index_cleanup_items WHERE artifact_id=?",b.artifactId())).isOne();
    }
}
