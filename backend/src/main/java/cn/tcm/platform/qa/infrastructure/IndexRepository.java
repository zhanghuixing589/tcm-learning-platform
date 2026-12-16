package cn.tcm.platform.qa.infrastructure;

import cn.tcm.platform.qa.domain.IndexManifest;
import cn.tcm.platform.qa.domain.IndexExecutionContracts;
import com.fasterxml.jackson.databind.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.sql.Statement;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Ledger persistence and identity fences, not a replacement for current RAG eligibility. */
@Repository
public class IndexRepository {
    private final JdbcTemplate db;private final TransactionTemplate tx;private final ObjectMapper json;
    public IndexRepository(JdbcTemplate db,PlatformTransactionManager manager,ObjectMapper json){this.db=db;this.tx=new TransactionTemplate(manager);this.json=json;}
    private long insert(String sql,Object... args){var key=new GeneratedKeyHolder();db.update(c->{var s=c.prepareStatement(sql,Statement.RETURN_GENERATED_KEYS);for(int i=0;i<args.length;i++)s.setObject(i+1,args[i]);return s;},key);return Objects.requireNonNull(key.getKey()).longValue();}
    private Map<String,Object> one(String sql,Object... args){var rows=db.queryForList(sql,args);if(rows.isEmpty())throw conflict();return rows.get(0);}
    private static long number(Map<String,Object> row,String key){return ((Number)row.get(key)).longValue();}
    private static IllegalArgumentException conflict(){return new IllegalArgumentException("Index ledger identity or version conflict");}
    private String encoded(JsonNode node){return IndexManifest.canonical(node);}
    private JsonNode parsed(Object value){try{return json.readTree(value.toString());}catch(Exception e){throw conflict();}}

    public long createGeneration(String name,JsonNode config){
        if(name==null||!name.matches("[A-Za-z0-9_-]{1,64}"))throw conflict();
        IndexExecutionContracts.fields(config,"contractVersion","namespace","providerCode","embeddingModel","embeddingDimensions","embeddingDistance","chunkVersion","factTemplateVersion","graphProjectionVersion");
        IndexExecutionContracts.integer(config,"contractVersion",2,2);
        for(String k:List.of("namespace","providerCode","chunkVersion","factTemplateVersion","graphProjectionVersion"))IndexExecutionContracts.string(config,k,"[A-Za-z0-9_.-]{1,64}");
        IndexExecutionContracts.string(config,"namespace","[A-Za-z0-9_-]{1,64}");
        IndexExecutionContracts.string(config,"embeddingModel","[A-Za-z0-9_.-]{1,160}");
        IndexExecutionContracts.integer(config,"embeddingDimensions",1,65536);IndexExecutionContracts.string(config,"embeddingDistance","cosine");
        return insert("INSERT INTO rag_index_generations(generation,config_hash,config) VALUES(?,?,?)",name,IndexManifest.hash(config),encoded(config));
    }
    public long createTarget(long generation,long resource,long revision){return tx.execute(s->{
        one("SELECT id FROM content_resources WHERE id=? AND resource_type='KNOWLEDGE' FOR UPDATE",resource);
        one("SELECT id FROM content_revisions WHERE id=? AND resource_id=?",revision,resource);
        one("SELECT id FROM rag_index_generations WHERE id=? AND status IN ('BUILDING','ACTIVE')",generation);
        return insert("INSERT INTO rag_index_targets(generation_id,resource_id,revision_id) VALUES(?,?,?)",generation,resource,revision);
    });}
    public long saveSnapshot(long target,long epoch,JsonNode manifest,int vectorCount,int graphCount,JsonNode graphCounts){return tx.execute(s->{
        one("SELECT id FROM rag_index_targets WHERE id=? AND target_epoch=? FOR UPDATE",target,epoch);
        if(!manifest.isObject()||!manifest.path("facts").isArray()||!manifest.path("nodes").isArray()||!manifest.path("chunks").isArray()||vectorCount<0||graphCount<0||!graphCounts.isObject())throw conflict();
        String body=encoded(manifest);if(body.getBytes(StandardCharsets.UTF_8).length>16*1024*1024||manifest.path("chunks").size()>8192||manifest.path("facts").size()>4096||manifest.path("nodes").size()>8192)throw conflict();
        return insert("INSERT INTO rag_index_snapshots(target_id,target_epoch,content_hash,fact_hash,manifest,expected_vector_count,expected_graph_count,graph_counts) VALUES(?,?,?,?,?,?,?,?)",target,epoch,IndexManifest.contentHash(manifest),IndexManifest.factHash(manifest),body,vectorCount,graphCount,encoded(graphCounts));
    });}
    public void bindSnapshot(long target,long epoch,long snapshot){tx.executeWithoutResult(s->{
        var t=one("SELECT * FROM rag_index_targets WHERE id=? AND target_epoch=? FOR UPDATE",target,epoch);
        one("SELECT id FROM rag_index_snapshots WHERE id=? AND target_id=? AND target_epoch=?",snapshot,target,epoch);
        if(t.get("desired_snapshot_id")!=null){if(number(t,"desired_snapshot_id")!=snapshot)throw conflict();return;}
        db.update("UPDATE rag_index_targets SET desired_snapshot_id=?,state='BUILDING',lock_version=lock_version+1 WHERE id=?",snapshot,target);
    });}
    public void pointArtifacts(long target,long epoch,long snapshot,long vector,long graph){tx.executeWithoutResult(s->{
        var t=one("SELECT * FROM rag_index_targets WHERE id=? AND target_epoch=? AND desired_snapshot_id=? FOR UPDATE",target,epoch,snapshot);
        var fixed=one("SELECT * FROM rag_index_snapshots WHERE id=? AND target_id=? AND target_epoch=?",snapshot,target,epoch);
        var rows=db.queryForList("SELECT * FROM rag_index_artifacts WHERE id IN (?,?) ORDER BY id FOR UPDATE",vector,graph);
        if(rows.size()!=2)throw conflict();
        for(var a:rows){String expected=number(a,"id")==vector?"VECTOR":"GRAPH";
            if(!expected.equals(a.get("channel"))||!"READY".equals(a.get("status"))||a.get("snapshot_id")==null||number(a,"snapshot_id")!=snapshot||number(a,"generation_id")!=number(t,"generation_id")||number(a,"revision_id")!=number(t,"revision_id")||!Objects.equals(a.get("content_hash"),fixed.get("content_hash"))||!Objects.equals(a.get("fact_hash"),fixed.get("fact_hash")))throw conflict();
            if(db.queryForObject("SELECT COUNT(*) FROM async_job_attempts WHERE id=? AND job_id=?",Long.class,number(a,"attempt_id"),number(a,"job_id"))!=1)throw conflict();
            if(db.queryForObject("SELECT COUNT(*) FROM rag_index_cleanup_items WHERE artifact_id=?",Long.class,number(a,"id"))!=0)throw conflict();
        }
        db.update("UPDATE rag_index_targets SET vector_artifact_id=?,graph_artifact_id=?,state='READY',lock_version=lock_version+1 WHERE id=?",vector,graph,target);
    });}
    public void addDependency(long snapshot,String kind,long object,Long revision,JsonNode observed){
        if(!Set.of("RESOURCE","OWNER","DOCUMENT").contains(kind)||object<1||revision!=null&&revision<1||!observed.isObject())throw conflict();
        insert("INSERT INTO rag_index_dependencies(snapshot_id,kind,object_id,fixed_revision_id,observed_state) VALUES(?,?,?,?,?)",snapshot,kind,object,revision,encoded(observed));
    }
    public void registerBatch(long artifact,int no,int count,String hash){tx.executeWithoutResult(s->{
        if(no<1||count<no||hash==null||!hash.matches("[a-f0-9]{64}"))throw conflict();
        var a=one("SELECT * FROM rag_index_artifacts WHERE id=? FOR UPDATE",artifact);
        var rows=db.queryForList("SELECT * FROM rag_index_batches WHERE artifact_id=? ORDER BY batch_no",artifact);
        for(var row:rows){if(number(row,"batch_count")!=count)throw conflict();if(number(row,"batch_no")==no){if(!hash.equals(row.get("batch_hash")))throw conflict();return;}}
        if(!"STAGING".equals(a.get("status"))||a.get("snapshot_id")==null)throw conflict();
        insert("INSERT INTO rag_index_batches(artifact_id,batch_no,batch_count,batch_hash) VALUES(?,?,?,?)",artifact,no,count,hash);
    });}
    public void verifyBatch(long artifact,int no,String hash,int actual,String digest){tx.executeWithoutResult(s->{
        if(actual<0||digest==null||!digest.matches("[a-f0-9]{64}"))throw conflict();
        one("SELECT id FROM rag_index_artifacts WHERE id=? FOR UPDATE",artifact);
        var row=one("SELECT * FROM rag_index_batches WHERE artifact_id=? AND batch_no=? FOR UPDATE",artifact,no);
        if(!Objects.equals(row.get("batch_hash"),hash))throw conflict();
        if("VERIFIED".equals(row.get("state"))){if(number(row,"actual_count")!=actual||!digest.equals(row.get("result_digest")))throw conflict();return;}
        db.update("UPDATE rag_index_batches SET state='VERIFIED',actual_count=?,result_digest=? WHERE id=?",actual,digest,row.get("id"));
    });}
    public void freezeCleanup(long job,Collection<Long> artifacts){tx.executeWithoutResult(s->{
        var ids=new TreeSet<>(artifacts);if(ids.isEmpty()||ids.size()>64||ids.size()!=artifacts.size())throw conflict();
        var j=one("SELECT * FROM async_jobs WHERE id=? AND job_type='REMOVE_INDEX' FOR UPDATE",job);var payload=parsed(j.get("payload"));
        long generation=Long.parseLong(IndexExecutionContracts.id(payload,"generationId"));
        var old=new TreeSet<>(db.queryForList("SELECT artifact_id FROM rag_index_cleanup_items WHERE remove_job_id=? ORDER BY artifact_id",Long.class,job));
        if(!old.isEmpty()){if(!old.equals(ids))throw conflict();return;}
        for(long artifact:ids){one("SELECT id FROM rag_index_artifacts WHERE id=? AND generation_id=? AND status IN ('DELETE_PENDING','RETIRED','REJECTED','FAILED','DELETED') FOR UPDATE",artifact,generation);
            if(db.queryForObject("SELECT COUNT(*) FROM rag_index_targets WHERE vector_artifact_id=? OR graph_artifact_id=?",Long.class,artifact,artifact)!=0)throw conflict();
            insert("INSERT INTO rag_index_cleanup_items(remove_job_id,artifact_id) VALUES(?,?)",job,artifact);
        }
    });}
}
