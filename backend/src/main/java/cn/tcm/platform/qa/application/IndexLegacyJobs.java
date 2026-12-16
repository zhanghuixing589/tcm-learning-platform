package cn.tcm.platform.qa.application;

import cn.tcm.platform.knowledge.application.RagEligibility;
import cn.tcm.platform.qa.domain.IndexManifest;
import cn.tcm.platform.qa.infrastructure.IndexRedisProperties;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.*;
import org.springframework.transaction.support.*;
import java.util.*;

/** Bounded per-row normalization; does not execute jobs or change available_at. */
@Service
public class IndexLegacyJobs {
    private final JdbcTemplate db;private final RagEligibility eligibility;private final IndexEvents events;private final ObjectMapper json;private final TransactionTemplate tx;private final String namespace;private long cursor;
    public IndexLegacyJobs(JdbcTemplate db,RagEligibility eligibility,IndexEvents events,ObjectMapper json,PlatformTransactionManager manager,IndexRedisProperties properties){this.db=db;this.eligibility=eligibility;this.events=events;this.json=json;namespace=properties.namespace();tx=new TransactionTemplate(manager);tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);}
    public synchronized int normalize(int limit){
        if(TransactionSynchronizationManager.isActualTransactionActive())throw new IllegalStateException("Batch normalization requires no outer transaction");
        if(limit<1||limit>100)throw new IllegalArgumentException("Invalid normalization budget");
        var ids=db.queryForList("SELECT id FROM async_jobs WHERE id>? AND available_at<=UTC_TIMESTAMP(3) AND job_type IN ('VECTOR_INDEX','GRAPH_SYNC') AND status IN ('QUEUED','RETRY_WAIT','RUNNING','DEAD') AND (payload IS NULL OR JSON_EXTRACT(payload,'$.contractVersion') IS NULL OR JSON_EXTRACT(payload,'$.contractVersion')=1) ORDER BY id LIMIT ?",Long.class,cursor,limit);
        if(ids.isEmpty()){cursor=0;return 0;}int changed=0;for(long id:ids){if(normalizeOne(id))changed++;cursor=id;}return changed;
    }
    public boolean normalizeOne(long id){return Boolean.TRUE.equals(tx.execute(s->{
        var located=db.queryForList("SELECT revision_id,payload FROM async_jobs WHERE id=?",id);if(located.isEmpty())return false;
        // Acquire the business resource before job/dispatch, consistent with event writers.
        if(located.get(0).get("revision_id")!=null)db.queryForList("SELECT r.id FROM content_resources r JOIN content_revisions v ON v.resource_id=r.id WHERE v.id=? FOR UPDATE",located.get(0).get("revision_id"));
        var rows=db.queryForList("SELECT *, (lease_until>UTC_TIMESTAMP(3)) AS live,(available_at<=UTC_TIMESTAMP(3)) AS due FROM async_jobs WHERE id=? FOR UPDATE",id);if(rows.isEmpty())return false;var j=rows.get(0);
        if(!Boolean.TRUE.equals(j.get("due"))&&(!(j.get("due") instanceof Number due)||due.intValue()==0))return false;
        if(!Set.of("VECTOR_INDEX","GRAPH_SYNC").contains(j.get("job_type"))||!Set.of("QUEUED","RETRY_WAIT","RUNNING","DEAD").contains(j.get("status")))return false;
        ObjectNode p;try{JsonNode raw=j.get("payload")==null?json.createObjectNode():json.readTree(j.get("payload").toString());if(!raw.isObject())return false;p=(ObjectNode)raw;}catch(Exception invalid){return false;}
        if(p.has("contractVersion")&&(!p.path("contractVersion").isIntegralNumber()||p.path("contractVersion").asInt()!=1))return false;
        if(p.hasNonNull("namespace")&&!namespace.equals(p.path("namespace").asText()))return false;
        if("RUNNING".equals(j.get("status"))&&j.get("live") instanceof Number n&&n.intValue()!=0)return false;
        if("RUNNING".equals(j.get("status"))){
            db.update("UPDATE async_job_attempts SET status='EXPIRED',finished_at=UTC_TIMESTAMP(3) WHERE job_id=? AND status='RUNNING'",id);
            db.update("UPDATE async_jobs SET status='RETRY_WAIT',lease_until=NULL,run_token=NULL,state_version=state_version+1 WHERE id=?",id);
        }
        if(p.path("intentVersion").asInt()==1){return !events.resumeWaiting(id).isEmpty();}
        long revision=j.get("revision_id")==null?0:((Number)j.get("revision_id")).longValue();
        try{eligibility.require(revision);}catch(IllegalStateException rejected){cancel(id,p,"LEGACY_INELIGIBLE",List.of());return true;}
        var generations=db.queryForList("SELECT id,config FROM rag_index_generations WHERE status IN ('ACTIVE','BUILDING') ORDER BY id");
        boolean available=generations.stream().anyMatch(g->{try{return namespace.equals(json.readTree(g.get("config").toString()).path("namespace").asText());}catch(Exception ignored){return false;}});
        if(!available){db.update("UPDATE async_jobs SET last_error='WAITING_FOR_GENERATION' WHERE id=?",id);return false;}
        var r=db.queryForMap("SELECT r.* FROM content_resources r JOIN content_revisions v ON v.resource_id=r.id WHERE v.id=?",revision);long resource=((Number)r.get("id")).longValue();
        events.resourceChanged(resource,"legacy:"+revision+":"+r.get("lock_version"));
        var replacements=db.queryForList("SELECT j.id FROM async_jobs j JOIN rag_index_targets t ON JSON_UNQUOTE(JSON_EXTRACT(j.payload,'$.targetId'))=CAST(t.id AS CHAR) AND JSON_EXTRACT(j.payload,'$.targetEpoch')=t.target_epoch WHERE t.resource_id=? AND t.revision_id=? AND JSON_UNQUOTE(JSON_EXTRACT(j.payload,'$.namespace'))=? AND JSON_EXTRACT(j.payload,'$.contractVersion')=2 AND j.status IN ('QUEUED','RETRY_WAIT','RUNNING','SUCCEEDED') ORDER BY j.id",Long.class,resource,revision,namespace);
        if(replacements.isEmpty())return false;cancel(id,p,"LEGACY_REPLACED",replacements);return true;
    }));}
    private void cancel(long id,ObjectNode p,String reason,List<Long> replacements){
        p.put("normalizationReason",reason);p.set("replacementJobIds",json.valueToTree(replacements.stream().map(String::valueOf).toList()));
        db.update("UPDATE async_jobs SET status='CANCELLED',payload=?,last_error=?,lease_until=NULL,run_token=NULL,state_version=state_version+1 WHERE id=?",IndexManifest.canonical(p),reason,id);
        db.update("UPDATE async_job_attempts SET status='EXPIRED',finished_at=UTC_TIMESTAMP(3) WHERE job_id=? AND status='RUNNING'",id);
        db.update("UPDATE rag_index_dispatches SET state='HANDLED',publish_owner=NULL,lease_until=NULL WHERE job_id=?",id);
    }
}
