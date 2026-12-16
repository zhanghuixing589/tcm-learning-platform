package cn.tcm.platform.qa.application;

import cn.tcm.platform.knowledge.application.RagEligibility;
import cn.tcm.platform.qa.domain.*;
import com.fasterxml.jackson.databind.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
public class IndexReadFence {
    private final JdbcTemplate db;
    private final RagEligibility eligibility;
    private final IndexManifestService manifests;
    private final ObjectMapper json;
    public IndexReadFence(JdbcTemplate db,RagEligibility eligibility,IndexManifestService manifests,ObjectMapper json){
        this.db=db;this.eligibility=eligibility;this.manifests=manifests;this.json=json;
    }
    JsonNode parse(Object data){
        try{return json.readTree(data.toString());}catch(Exception e){throw new IllegalStateException("INDEX_LEDGER_INVALID");}
    }
    boolean eligible(long id){return !eligibility.eligible(List.of(id)).isEmpty();}
    void requireSnapshot(long snapshot,boolean lock){
        var row=db.queryForMap("SELECT * FROM rag_index_snapshots WHERE id=?",snapshot);
        var m=parse(row.get("manifest"));
        if(!IndexManifest.contentHash(m).equals(row.get("content_hash"))||!IndexManifest.factHash(m).equals(row.get("fact_hash")))throw new IllegalStateException("SNAPSHOT_INVALID");
        if(lock){
            for(var d:db.queryForList("SELECT * FROM rag_index_dependencies WHERE snapshot_id=? ORDER BY FIELD(kind,'OWNER','DOCUMENT','RESOURCE'),object_id",snapshot)){
                String kind=d.get("kind").toString();
                String table=switch(kind){case "OWNER"->"sys_users";case "RESOURCE"->"content_resources";case "DOCUMENT"->"source_documents";default->throw new IllegalStateException();};
                long id=((Number)d.get("object_id")).longValue();
                db.queryForList("SELECT id FROM "+table+" WHERE id=? FOR UPDATE",id);
                if(!IndexManifest.canonical(parse(d.get("observed_state"))).equals(IndexManifest.canonical(manifests.observe(kind,id,null))))throw new IllegalStateException("SNAPSHOT_STALE");
            }
        }
        long revision=m.path("revisionId").asLong();
        eligibility.require(revision);
        for(var f:m.path("facts"))eligibility.requireRelation(revision,f.path("targetRevisionId").asLong(),f.path("evidenceId").asLong());
    }
    @Transactional(readOnly=true)
    public boolean canRead(long artifact,String configHash){
        var rows=db.queryForList("""
            SELECT a.snapshot_id FROM rag_index_artifacts a
            JOIN rag_index_head h ON h.id=1 AND h.active_generation_id=a.generation_id
            JOIN rag_index_generations g ON g.id=a.generation_id AND g.status='ACTIVE' AND g.config_hash=?
            JOIN rag_index_targets t ON t.generation_id=g.id AND t.desired_snapshot_id=a.snapshot_id AND t.revision_id=a.revision_id
            JOIN rag_index_snapshots s ON s.id=a.snapshot_id AND s.target_epoch=t.target_epoch AND s.target_id=t.id
            JOIN rag_index_artifacts v ON v.id=t.vector_artifact_id AND v.channel='VECTOR' AND v.status='READY' AND v.snapshot_id=s.id
            JOIN rag_index_artifacts p ON p.id=t.graph_artifact_id AND p.channel='GRAPH' AND p.status='READY' AND p.snapshot_id=s.id
            WHERE a.id=? AND a.id IN (v.id,p.id) AND t.state='READY' AND v.generation_id=g.id AND p.generation_id=g.id
              AND v.revision_id=t.revision_id AND p.revision_id=t.revision_id AND v.content_hash=s.content_hash AND p.content_hash=s.content_hash AND v.fact_hash=s.fact_hash AND p.fact_hash=s.fact_hash
            """,Long.class,configHash,artifact);
        if(rows.size()!=1)return false;
        try{requireSnapshot(rows.get(0),false);return true;}catch(IllegalStateException rejected){return false;}
    }
}
