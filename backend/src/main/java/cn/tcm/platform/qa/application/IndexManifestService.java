package cn.tcm.platform.qa.application;

import cn.tcm.platform.knowledge.application.RagEligibility;
import cn.tcm.platform.knowledge.domain.RagEvidenceSnapshot;
import cn.tcm.platform.qa.domain.*;
import cn.tcm.platform.source.application.SourceReader;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Fixed SQL facts and reconstructed evidence. No model or external store access. */
@Service
public class IndexManifestService {
    public record Dependency(String kind,long object,Long revision,JsonNode observed) {
        public Dependency {observed=observed.deepCopy();}
        @Override public JsonNode observed(){return observed.deepCopy();}
    }
    public record Candidate(long revision,JsonNode manifest,List<Dependency> dependencies) {
        public Candidate {manifest=manifest.deepCopy();dependencies=List.copyOf(dependencies);}
        @Override public JsonNode manifest(){return manifest.deepCopy();}
    }
    private final JdbcTemplate db;private final ObjectMapper json;private final RagEligibility eligibility;private final SourceReader reader;
    public IndexManifestService(JdbcTemplate db,ObjectMapper json,RagEligibility eligibility,SourceReader reader){this.db=db;this.json=json;this.eligibility=eligibility;this.reader=reader;}
    static long num(Map<String,Object> r,String k){return ((Number)r.get(k)).longValue();}
    private JsonNode tree(Object value){try{return json.readTree(value.toString());}catch(Exception e){throw new IllegalStateException("ANCHOR_INVALID");}}
    public JsonNode observe(String kind,long object,Long revision){
        String sql=switch(kind){
            case "OWNER"->"SELECT id,status,credential_version FROM sys_users WHERE id=?";
            case "DOCUMENT"->"SELECT id,review_state,availability,rights_status,rag_use_allowed,quote_display_allowed,approved_use,approved_coverage,reviewed_reading_edition_id,reviewed_parse_run_id,lock_version FROM source_documents WHERE id=?";
            case "RESOURCE"->"SELECT id,owner_id,published_revision_id,visibility_status,lock_version FROM content_resources WHERE id=?";
            default->throw new IllegalArgumentException("Invalid dependency kind");};
        var rows=db.queryForList(sql,object);return rows.isEmpty()?json.createObjectNode():json.valueToTree(rows.get(0));
    }
    private void dependency(Map<String,Dependency> deps,String kind,long object,Long revision){deps.putIfAbsent(kind+":"+object+":"+revision,new Dependency(kind,object,revision,observe(kind,object,revision)));}
    private void dependencies(Map<String,Dependency> deps,long revision){
        var rows=db.queryForList("SELECT r.id,r.owner_id FROM content_revisions v JOIN content_resources r ON r.id=v.resource_id WHERE v.id=?",revision);
        if(rows.isEmpty())throw new IllegalStateException("RELATION_TARGET_INVALID");var r=rows.get(0);
        dependency(deps,"RESOURCE",num(r,"id"),revision);dependency(deps,"OWNER",num(r,"owner_id"),null);
        for(var e:db.queryForList("SELECT DISTINCT document_id FROM revision_evidence WHERE revision_id=? ORDER BY document_id",revision))dependency(deps,"DOCUMENT",num(e,"document_id"),null);
    }
    private ObjectNode node(long revision){
        var rows=db.queryForList("SELECT v.resource_id,n.* FROM content_revisions v JOIN knowledge_revision_names n ON n.revision_id=v.id WHERE v.id=?",revision);
        if(rows.isEmpty())throw new IllegalStateException("FIXED_NAME_MISSING");var r=rows.get(0);
        var n=json.createObjectNode().put("resourceId",Long.toString(num(r,"resource_id"))).put("revisionId",Long.toString(revision)).put("knowledgeType",r.get("knowledge_type").toString()).put("canonicalName",r.get("canonical_name").toString());
        n.set("aliases",json.valueToTree(db.queryForList("SELECT alias FROM knowledge_revision_aliases WHERE revision_id=? ORDER BY alias",String.class,revision)));return n;
    }
    private ObjectNode chunk(RagEvidenceSnapshot e,String key,String kind,String text,String quote,JsonNode locator,String fact){
        var n=json.createObjectNode().put("chunkKey",key).put("kind",kind).put("resourceId",e.resourceId()).put("revisionId",e.revisionId()).put("evidenceId",e.evidenceId()).put("documentId",e.documentId()).put("parseRunId",e.parseRunId()).put("readingEditionId",e.readingEditionId()).put("segmentId",e.segmentId()).put("quoteHash",IndexManifest.textHash(quote)).put("parentQuoteHash",e.quoteHash()).put("text",text).put("quoteText",quote).put("factKey",fact);
        n.set("locator",locator);return n;
    }
    private void evidenceChunks(RagEvidenceSnapshot e,ArrayNode chunks){
        // A logical separator is part of the parent's joined quote, never an invented block offset.
        int length=e.quoteText().codePointCount(0,e.quoteText().length());
        var edition=db.queryForMap("SELECT * FROM source_reading_editions WHERE id=? AND document_id=?",Long.parseLong(e.readingEditionId()),Long.parseLong(e.documentId()));
        var separators=new HashSet<Integer>();int position=0;for(var range:e.locator().path("ranges")){if(position>0)separators.add(position-1);position+=range.path("end").asInt()-range.path("start").asInt()+1;}
        int window=0;
        for(int start=0;start<length;){
            int end=Math.min(start+800,length),offset=0;var ranges=json.createArrayNode();var pieces=new ArrayList<String>();
            // Do not create unrepresentable leading/trailing separators. Shorten by at most
            // the required boundary adjustment, retaining exactly 80 code points of overlap.
            if(end<length)while(separators.contains(end-1)||separators.contains(end-80))end--;
            for(var range:e.locator().path("ranges")){
                int a=range.path("start").asInt(),b=range.path("end").asInt(),n=b-a;
                int lo=Math.max(start,offset),hi=Math.min(end,offset+n);
                if(lo<hi){var sub=(ObjectNode)range.deepCopy();sub.put("start",a+lo-offset).put("end",a+hi-offset);ranges.add(sub);
                    String body=db.queryForObject("SELECT body FROM source_reading_blocks WHERE id=? AND edition_id=?",String.class,range.path("blockId").asLong(),Long.parseLong(e.readingEditionId()));
                    pieces.add(body.substring(body.offsetByCodePoints(0,a+lo-offset),body.offsetByCodePoints(0,a+hi-offset)));}
                offset+=n+1;
            }
            if(!ranges.isEmpty()){
                var rebuilt=reader.reconstruct(Long.parseLong(e.documentId()),edition,ranges,String.join("\n",pieces));
                JsonNode locator=json.valueToTree(rebuilt.locator());
                chunks.add(chunk(e,"e_"+e.evidenceId()+"_"+(++window),"EVIDENCE",rebuilt.quote(),rebuilt.quote(),locator,null));
                if(chunks.size()>8192)throw new IllegalStateException("SNAPSHOT_LIMIT_EXCEEDED");
            }
            if(end==length)break;start=end-80;
        }
    }
    public Candidate prepare(long revision){
        var deps=new LinkedHashMap<String,Dependency>();dependencies(deps,revision);
        var evidence=eligibility.require(revision);var chunks=json.createArrayNode();var facts=json.createArrayNode();var nodes=json.createArrayNode();var excluded=json.createArrayNode();
        ObjectNode source=node(revision);nodes.add(source);var byEvidence=new HashMap<Long,RagEvidenceSnapshot>();
        for(var e:evidence){byEvidence.put(Long.parseLong(e.evidenceId()),e);evidenceChunks(e,chunks);}
        var relations=db.queryForList("SELECT id,target_resource_id,target_revision_id,relation_type,evidence_id,NULL AS role,NULL AS dose_text,'r' AS kind FROM knowledge_relations WHERE source_revision_id=? UNION ALL SELECT id,herb_resource_id,herb_revision_id,'CONTAINS',evidence_id,role,dose_text,'i' FROM formula_ingredients WHERE formula_revision_id=? ORDER BY kind,id",revision,revision);
        var nodeIds=new HashSet<Long>();nodeIds.add(revision);
        for(var r:relations){
            long target=num(r,"target_revision_id"),eid=num(r,"evidence_id");String key=r.get("kind")+"_"+r.get("id");
            dependencies(deps,target);
            ObjectNode targetNode;
            try{eligibility.requireRelation(revision,target,eid);targetNode=node(target);
                if(!targetNode.path("resourceId").asText().equals(Long.toString(num(r,"target_resource_id")))||targetNode.path("resourceId").equals(source.path("resourceId")))throw new IllegalStateException("RELATION_TARGET_INVALID");
                if("CONTAINS".equals(r.get("relation_type"))&&(!"FORMULA".equals(source.path("knowledgeType").asText())||!"HERB".equals(targetNode.path("knowledgeType").asText())))throw new IllegalStateException("RELATION_TARGET_INVALID");
            }catch(IllegalStateException rejected){excluded.add(json.createObjectNode().put("factKey",key).put("reason","RELATION_TARGET_INVALID"));continue;}
            var e=byEvidence.get(eid);if(e==null)throw new IllegalStateException("ANCHOR_INVALID");
            var f=json.createObjectNode().put("factKey",key).put("sourceResourceId",e.resourceId()).put("sourceRevisionId",e.revisionId()).put("targetResourceId",targetNode.path("resourceId").asText()).put("targetRevisionId",Long.toString(target)).put("relationType",r.get("relation_type").toString()).put("evidenceId",Long.toString(eid)).put("role",Objects.toString(r.get("role"),null)).put("doseText",Objects.toString(r.get("dose_text"),null));
            String relation=switch(r.get("relation_type").toString()){case "CONTAINS"->"包含";case "HAS_EFFECT"->"具有功效";case "INDICATED_FOR"->"主治";case "ENTERS_MERIDIAN"->"归经";case "COMPATIBLE_WITH"->"配伍";case "RELATED_TO"->"相关";default->throw new IllegalStateException("RELATION_TARGET_INVALID");};
            String text=source.path("canonicalName").asText()+"："+relation+"："+targetNode.path("canonicalName").asText()+"。角色："+Objects.toString(r.get("role"),"未指定")+"；原文剂量："+Objects.toString(r.get("dose_text"),"未记载")+"。";
            facts.add(f);chunks.add(chunk(e,"f_"+key,"FACT",text,e.quoteText(),e.locator(),key));if(nodeIds.add(target))nodes.add(targetNode);
        }
        var m=json.createObjectNode().put("contractVersion",2).put("revisionId",Long.toString(revision));m.set("chunks",chunks);m.set("facts",facts);m.set("nodes",nodes);m.set("excludedFacts",excluded);
        if(chunks.size()>8192||facts.size()>4096||nodes.size()>8192||IndexManifest.canonical(m).getBytes(StandardCharsets.UTF_8).length>16*1024*1024)throw new IllegalStateException("SNAPSHOT_LIMIT_EXCEEDED");
        return new Candidate(revision,m,new ArrayList<>(deps.values()));
    }
    /** Fully encoded v2 requests with repeated required nodes and stable whole-snapshot hashes. */
    public List<IndexExecutionContracts.Payload> batches(Candidate candidate,JsonNode context){
        var m=candidate.manifest();var result=new ArrayList<ObjectNode>();var current=json.createArrayNode();
        for(var chunk:m.path("chunks")){
            current.add(chunk);ObjectNode trial=request(m,context,current,result.size()+1,Integer.MAX_VALUE);
            if(current.size()>64||trial.path("facts").size()>64||trial.path("nodes").size()>128||IndexManifest.canonical(trial).getBytes(StandardCharsets.UTF_8).length>2*1024*1024){
                current.remove(current.size()-1);if(current.isEmpty())throw new IllegalStateException("SNAPSHOT_LIMIT_EXCEEDED");
                result.add(request(m,context,current,result.size()+1,Integer.MAX_VALUE));current=json.createArrayNode().add(chunk);
                trial=request(m,context,current,result.size()+1,Integer.MAX_VALUE);
                if(IndexManifest.canonical(trial).getBytes(StandardCharsets.UTF_8).length>2*1024*1024)throw new IllegalStateException("SNAPSHOT_LIMIT_EXCEEDED");
            }
        }
        if(!current.isEmpty())result.add(request(m,context,current,result.size()+1,Integer.MAX_VALUE));
        var output=new ArrayList<IndexExecutionContracts.Payload>();
        for(int i=0;i<result.size();i++){var batch=result.get(i).put("batchCount",result.size());batch.put("batchHash",IndexManifest.batchHash(batch));output.add(IndexExecutionContracts.upsert(batch));}
        return List.copyOf(output);
    }
    private ObjectNode request(JsonNode m,JsonNode context,ArrayNode chunks,int no,int count){
        ObjectNode p=context.deepCopy();p.put("contentHash",IndexManifest.contentHash(m)).put("factHash",IndexManifest.factHash(m)).put("batchNo",no).put("batchCount",count).put("batchHash","0".repeat(64));p.set("chunks",chunks.deepCopy());
        var factKeys=new HashSet<String>();var identities=new HashSet<String>();for(var c:chunks){identities.add(c.path("revisionId").asText());if(c.hasNonNull("factKey"))factKeys.add(c.path("factKey").asText());}
        var facts=json.createArrayNode();for(var f:m.path("facts"))if(factKeys.contains(f.path("factKey").asText())){facts.add(f);identities.add(f.path("sourceRevisionId").asText());identities.add(f.path("targetRevisionId").asText());}
        var nodes=json.createArrayNode();for(var n:m.path("nodes"))if(identities.contains(n.path("revisionId").asText()))nodes.add(n);p.set("facts",facts);p.set("nodes",nodes);return p;
    }
}
