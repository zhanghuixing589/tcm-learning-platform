package cn.tcm.platform.qa.application;

import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.qa.domain.IndexManifest;
import cn.tcm.platform.qa.infrastructure.*;
import com.fasterxml.jackson.databind.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.time.Instant;
import java.util.*;

/** SQL-only business integration. Independent of source/knowledge services to avoid cycles. */
@Service
public class IndexEvents {
    private final JdbcTemplate db;private final ObjectMapper json;private final IndexOutbox outbox;private final IndexRepository ledger;private final String namespace;private final ContentSupport c;
    public IndexEvents(JdbcTemplate db,ObjectMapper json,IndexOutbox outbox,IndexRepository ledger,IndexRedisProperties properties){this.db=db;this.json=json;this.outbox=outbox;this.ledger=ledger;namespace=properties.namespace();c=new ContentSupport(db);}
    private static long num(Map<String,Object> r,String k){return ((Number)r.get(k)).longValue();}
    private void transaction(){if(!TransactionSynchronizationManager.isActualTransactionActive())throw new IllegalStateException("Index event requires business transaction");}
    @Transactional(propagation=Propagation.MANDATORY)
    public void resourceChanged(long resource,String event){changed(new TreeSet<>(Set.of(resource)),event);}
    @Transactional(propagation=Propagation.MANDATORY)
    public void documentChanged(long document,String event){
        transaction();var ids=new TreeSet<>(db.queryForList("SELECT DISTINCT v.resource_id FROM revision_evidence e JOIN content_revisions v ON v.id=e.revision_id JOIN content_resources r ON r.id=v.resource_id WHERE e.document_id=? AND r.published_revision_id=v.id",Long.class,document));
        ids.addAll(db.queryForList("SELECT DISTINCT t.resource_id FROM rag_index_dependencies d JOIN rag_index_targets t ON t.desired_snapshot_id=d.snapshot_id WHERE d.kind='DOCUMENT' AND d.object_id=?",Long.class,document));changed(ids,event);
    }
    @Transactional(propagation=Propagation.MANDATORY)
    public void ownerChanged(long owner,String event){transaction();changed(new TreeSet<>(db.queryForList("SELECT id FROM content_resources WHERE owner_id=? AND resource_type='KNOWLEDGE' AND published_revision_id IS NOT NULL",Long.class,owner)),event);}
    private void changed(TreeSet<Long> initial,String event){
        transaction();if(event==null||event.length()>160)throw new IllegalArgumentException("Invalid event identity");
        var ids=new TreeSet<>(initial);
        for(long id:initial){
            ids.addAll(db.queryForList("SELECT r.id FROM knowledge_relations f JOIN content_resources r ON r.published_revision_id=f.source_revision_id WHERE f.target_resource_id=? UNION SELECT r.id FROM formula_ingredients f JOIN content_resources r ON r.published_revision_id=f.formula_revision_id WHERE f.herb_resource_id=?",Long.class,id,id));
            ids.addAll(db.queryForList("SELECT DISTINCT t.resource_id FROM rag_index_dependencies d JOIN rag_index_targets t ON t.desired_snapshot_id=d.snapshot_id WHERE d.kind='RESOURCE' AND d.object_id=?",Long.class,id));
        }
        // Acquire the complete affected resource set before taking any generation lock.
        // Otherwise independent events could retain a generation while awaiting a later resource.
        for(long resource:ids)db.queryForList("SELECT id FROM content_resources WHERE id=? FOR UPDATE",resource);
        boolean changed=false;
        for(long resource:ids){
            var rows=db.queryForList("SELECT * FROM content_resources WHERE id=? AND resource_type='KNOWLEDGE' FOR UPDATE",resource);if(rows.isEmpty()||rows.get(0).get("published_revision_id")==null)continue;
            long revision=num(rows.get(0),"published_revision_id");String key="q1:intent:"+IndexManifest.textHash(namespace+":"+event)+":"+resource;
            if(!db.queryForList("SELECT id FROM async_jobs WHERE idempotency_key=? FOR UPDATE",key).isEmpty())continue;
            var payload=json.createObjectNode().put("intentVersion",1).put("namespace",namespace).put("resourceId",Long.toString(resource)).put("eventKey",event).put("state","WAITING_FOR_GENERATION");
            long intent=c.insert("INSERT INTO async_jobs(job_type,idempotency_key,revision_id,payload,last_error) VALUES('VECTOR_INDEX',?,?,?,'WAITING_FOR_GENERATION')",key,revision,IndexManifest.canonical(payload));
            apply(intent,resource,revision,payload);changed=true;
        }
        if(changed)db.update("UPDATE rag_index_head SET catalog_version=catalog_version+1");
    }
    private List<Map<String,Object>> generations(){
        var all=db.queryForList("SELECT * FROM rag_index_generations ORDER BY id");
        return all.stream().filter(g->{try{var cfg=json.readTree(g.get("config").toString());return namespace.equals(cfg.path("namespace").asText())&&g.get("config_hash").equals(IndexManifest.hash(cfg));}catch(Exception invalid){return false;}}).toList();
    }
    /** Caller owns the intent row and resource; waiting events coalesce into the current revision. */
    @Transactional(propagation=Propagation.MANDATORY)
    public List<Long> resumeWaiting(long intent){
        transaction();var located=db.queryForMap("SELECT * FROM async_jobs WHERE id=?",intent);JsonNode initial;
        try{initial=json.readTree(located.get("payload").toString());}catch(Exception invalid){return List.of();}
        if(initial.path("intentVersion").asInt()!=1||!namespace.equals(initial.path("namespace").asText())||!initial.path("resourceId").asText().matches("[1-9][0-9]{0,18}"))return List.of();
        long resource=Long.parseLong(initial.path("resourceId").asText());var r=db.queryForMap("SELECT * FROM content_resources WHERE id=? FOR UPDATE",resource);
        var j=db.queryForMap("SELECT * FROM async_jobs WHERE id=? FOR UPDATE",intent);JsonNode p;
        try{p=json.readTree(j.get("payload").toString());}catch(Exception invalid){return List.of();}
        if(!namespace.equals(p.path("namespace").asText())||p.path("intentVersion").asInt()!=1||!"WAITING_FOR_GENERATION".equals(p.path("state").asText())||!Set.of("QUEUED","RETRY_WAIT").contains(j.get("status")))return List.of();
        if(r.get("published_revision_id")==null)return List.of();
        return apply(intent,resource,num(r,"published_revision_id"),(com.fasterxml.jackson.databind.node.ObjectNode)p);
    }
    private List<Long> apply(long intent,long resource,long revision,com.fasterxml.jackson.databind.node.ObjectNode payload){
        var replacements=new ArrayList<Long>();boolean build=false;
        var processed=new TreeSet<Long>();for(var id:payload.path("processedGenerationIds"))processed.add(id.asLong());
        for(var g:generations()){
            long generation=num(g,"id");
            if(processed.contains(generation))continue;
            if("READY".equals(g.get("status"))){
                db.update("UPDATE rag_index_generations SET status='BUILDING',check_state='FAILED' WHERE id=? AND status='READY'",generation);
                g.put("status","BUILDING");
            }
            boolean executable=Set.of("BUILDING","ACTIVE").contains(g.get("status"));
            var targets=db.queryForList("SELECT * FROM rag_index_targets WHERE generation_id=? AND resource_id=? FOR UPDATE",generation,resource);
            if(targets.isEmpty()&&!executable)continue;
            long target,epoch;
            if(targets.isEmpty()){target=ledger.createTarget(generation,resource,revision);epoch=1;}
            else{
                var t=targets.get(0);target=num(t,"id");epoch=num(t,"target_epoch")+1;
                // Current pointers disappear in the same transaction as business invalidation.
                db.update("UPDATE rag_index_targets SET revision_id=?,target_epoch=?,desired_snapshot_id=NULL,vector_artifact_id=NULL,graph_artifact_id=NULL,state='DIRTY',last_error=NULL,lock_version=lock_version+1 WHERE id=?",revision,epoch,target);
                var jobs=db.queryForList("SELECT id FROM async_jobs WHERE JSON_UNQUOTE(JSON_EXTRACT(payload,'$.targetId'))=? AND job_type IN ('VECTOR_INDEX','GRAPH_SYNC') AND status IN ('QUEUED','RETRY_WAIT','RUNNING') ORDER BY id FOR UPDATE",Long.toString(target));
                for(var j:jobs){long id=num(j,"id");db.update("UPDATE async_jobs SET status='CANCELLED',run_token=NULL,lease_until=NULL,last_error='TARGET_SUPERSEDED',state_version=state_version+1 WHERE id=?",id);db.update("UPDATE rag_index_dispatches SET state='HANDLED',publish_owner=NULL,lease_until=NULL WHERE job_id=?",id);db.update("UPDATE async_job_attempts SET status='EXPIRED',finished_at=UTC_TIMESTAMP(3) WHERE job_id=? AND status='RUNNING'",id);}
            }
            // Also retire pre-snapshot artifacts; an already pending exact cleanup is reused.
            var artifacts=db.queryForList("""
                SELECT a.id FROM rag_index_artifacts a JOIN content_revisions v ON v.id=a.revision_id
                LEFT JOIN rag_index_snapshots s ON s.id=a.snapshot_id
                WHERE a.generation_id=? AND v.resource_id=? AND a.status<>'DELETED'
                 AND (a.snapshot_id IS NULL OR (s.target_id=? AND s.target_epoch<?))
                 AND NOT EXISTS(SELECT 1 FROM rag_index_cleanup_items ci JOIN async_jobs j ON j.id=ci.remove_job_id
                   WHERE ci.artifact_id=a.id AND j.status IN ('QUEUED','RETRY_WAIT','RUNNING'))
                ORDER BY a.id FOR UPDATE
                """,Long.class,generation,resource,target,epoch);
            for(long id:artifacts)db.update("UPDATE rag_index_artifacts SET status='DELETE_PENDING' WHERE id=?",id);
            for(int start=0;start<artifacts.size();start+=64){long remove=outbox.enqueueRemoval(generation,"e"+intent,start/64,Instant.now());ledger.freezeCleanup(remove,artifacts.subList(start,Math.min(start+64,artifacts.size())));}
            if(executable){replacements.add(outbox.enqueueBuild("VECTOR_INDEX",target,epoch,Instant.now()));replacements.add(outbox.enqueueBuild("GRAPH_SYNC",target,epoch,Instant.now()));build=true;}
            else db.update("UPDATE rag_index_targets SET state='EXCLUDED',last_error='GENERATION_RETIRED' WHERE id=?",target);
            db.update("UPDATE rag_index_generations SET build_epoch=build_epoch+1,catalog_version=catalog_version+1 WHERE id=?",generation);
            processed.add(generation);
        }
        payload.set("processedGenerationIds",json.valueToTree(processed.stream().map(String::valueOf).toList()));
        db.update("UPDATE async_jobs SET payload=? WHERE id=?",IndexManifest.canonical(payload),intent);
        if(build){payload.put("state","REPLACED");payload.set("replacementJobIds",json.valueToTree(replacements.stream().map(String::valueOf).toList()));db.update("UPDATE async_jobs SET status='CANCELLED',payload=?,last_error='INTENT_REPLACED',state_version=state_version+1 WHERE id=?",IndexManifest.canonical(payload),intent);}
        return List.copyOf(replacements);
    }
}
