package cn.tcm.platform.qa.application;

import cn.tcm.platform.qa.domain.IndexManifest;
import cn.tcm.platform.qa.infrastructure.IndexRepository;
import cn.tcm.platform.knowledge.application.RagEligibility;
import com.fasterxml.jackson.databind.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.*;
import org.springframework.transaction.support.*;
import java.util.*;

/** Candidate construction is outside the commit transaction; stale candidates never bind. */
@Service
public class IndexTargetService {
    private final JdbcTemplate db;private final IndexManifestService manifests;private final IndexRepository ledger;private final RagEligibility eligibility;private final ObjectMapper json;private final TransactionTemplate tx;
    public IndexTargetService(JdbcTemplate db,IndexManifestService manifests,IndexRepository ledger,RagEligibility eligibility,ObjectMapper json,PlatformTransactionManager manager){this.db=db;this.manifests=manifests;this.ledger=ledger;this.eligibility=eligibility;this.json=json;tx=new TransactionTemplate(manager);tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);}
    public long prepare(long target,long epoch){
        if(TransactionSynchronizationManager.isActualTransactionActive())throw new IllegalStateException("Snapshot preparation requires no outer transaction");
        var t=db.queryForMap("SELECT * FROM rag_index_targets WHERE id=? AND target_epoch=?",target,epoch);
        long revision=IndexManifestService.num(t,"revision_id");
        IndexManifestService.Candidate candidate;
        try{candidate=manifests.prepare(revision);}catch(IllegalStateException rejected){
            String reason=rejected.getMessage();if(reason==null||!reason.matches("[A-Z_]{1,80}"))reason="SNAPSHOT_INVALID";
            boolean excluded=Set.of("RESOURCE_UNAVAILABLE","RESOURCE_NOT_CURRENT","SOURCE_UNAVAILABLE","RIGHTS_NOT_GRANTED","ANCHOR_INVALID","RELATION_TARGET_INVALID").contains(reason);
            String code=reason;tx.executeWithoutResult(s->{
                var rows=db.queryForList("SELECT generation_id FROM rag_index_targets WHERE id=? AND target_epoch=? AND desired_snapshot_id IS NULL FOR UPDATE",target,epoch);
                if(rows.isEmpty())return;
                db.update("UPDATE rag_index_targets SET state=?,last_error=?,lock_version=lock_version+1 WHERE id=? AND target_epoch=?",excluded?"EXCLUDED":"DIRTY",code,target,epoch);
                for(var job:db.queryForList("SELECT id FROM async_jobs WHERE job_type IN ('VECTOR_INDEX','GRAPH_SYNC') AND JSON_UNQUOTE(JSON_EXTRACT(payload,'$.targetId'))=? AND JSON_EXTRACT(payload,'$.targetEpoch')=? AND status IN ('QUEUED','RETRY_WAIT','RUNNING') ORDER BY id FOR UPDATE",Long.toString(target),epoch)){
                    db.update("UPDATE async_jobs SET status=?,last_error=?,run_token=NULL,lease_until=NULL,state_version=state_version+1 WHERE id=?",excluded?"CANCELLED":"DEAD",code,job.get("id"));
                    db.update("UPDATE rag_index_dispatches SET state='HANDLED',publish_owner=NULL,lease_until=NULL WHERE job_id=?",job.get("id"));
                    db.update("UPDATE async_job_attempts SET status=?,error_message=?,finished_at=UTC_TIMESTAMP(3) WHERE job_id=? AND status='RUNNING'",excluded?"EXPIRED":"FAILED",code,job.get("id"));
                }
                db.update("UPDATE rag_index_generations SET build_epoch=build_epoch+1 WHERE id=?",rows.get(0).get("generation_id"));
            });throw rejected;
        }
        return commit(target,epoch,candidate);
    }
    public long commit(long target,long epoch,IndexManifestService.Candidate candidate){
        // Reserve the largest identity envelope before persisting a usable snapshot.
        var envelope=json.createObjectNode().put("contractVersion",2).put("jobId",Long.toString(Long.MAX_VALUE)).put("attemptNo",Integer.MAX_VALUE).put("generation","g".repeat(64)).put("artifactId",Long.toString(Long.MAX_VALUE)).put("configHash","a".repeat(64));
        manifests.batches(candidate,envelope.put("channel","VECTOR"));manifests.batches(candidate,envelope.put("channel","GRAPH"));
        return tx.execute(s->{
        var deps=new ArrayList<>(candidate.dependencies());
        deps.sort(Comparator.comparingInt((IndexManifestService.Dependency d)->switch(d.kind()){case "OWNER"->0;case "DOCUMENT"->1;default->2;}).thenComparingLong(IndexManifestService.Dependency::object));
        for(var d:deps){String table=switch(d.kind()){case "OWNER"->"sys_users";case "DOCUMENT"->"source_documents";case "RESOURCE"->"content_resources";default->throw new IllegalArgumentException("Invalid dependency");};
            db.queryForList("SELECT id FROM "+table+" WHERE id=? FOR UPDATE",d.object());
            if(!IndexManifest.canonical(d.observed()).equals(IndexManifest.canonical(manifests.observe(d.kind(),d.object(),d.revision()))))throw new IllegalStateException("SNAPSHOT_STALE");
        }
        eligibility.require(candidate.revision());
        var rows=db.queryForList("SELECT * FROM rag_index_targets WHERE id=? AND target_epoch=? AND revision_id=? AND state<>'EXCLUDED' FOR UPDATE",target,epoch,candidate.revision());
        if(rows.isEmpty())throw new IllegalStateException("SNAPSHOT_STALE");var t=rows.get(0);
        if(db.queryForObject("SELECT COUNT(*) FROM rag_index_generations WHERE id=? AND status IN ('BUILDING','ACTIVE')",Long.class,t.get("generation_id"))!=1)throw new IllegalStateException("SNAPSHOT_STALE");
        var m=candidate.manifest();
        if(t.get("desired_snapshot_id")!=null){var previous=db.queryForMap("SELECT id,content_hash FROM rag_index_snapshots WHERE id=?",t.get("desired_snapshot_id"));if(!IndexManifest.contentHash(m).equals(previous.get("content_hash")))throw new IllegalStateException("SNAPSHOT_STALE");return IndexManifestService.num(previous,"id");}
        int n=m.path("nodes").size(),e=(int)java.util.stream.StreamSupport.stream(m.path("chunks").spliterator(),false).map(c->c.path("evidenceId").asText()).distinct().count(),f=m.path("facts").size();
        var counts=json.createObjectNode().put("knowledgeNodes",n).put("evidenceNodes",e).put("factNodes",f).put("hasEvidenceEdges",f).put("sourceEdges",f).put("targetEdges",f);
        long snapshot=ledger.saveSnapshot(target,epoch,m,m.path("chunks").size(),n+e+f,counts);
        for(var d:deps)ledger.addDependency(snapshot,d.kind(),d.object(),d.revision(),d.observed());
        ledger.bindSnapshot(target,epoch,snapshot);
        db.update("UPDATE rag_index_generations SET build_epoch=build_epoch+1 WHERE id=?",t.get("generation_id"));return snapshot;
    });}
}
