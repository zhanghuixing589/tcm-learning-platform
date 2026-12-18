package cn.tcm.platform.qa.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.knowledge.application.RagEligibility;
import cn.tcm.platform.knowledge.domain.RagEvidenceSnapshot;
import cn.tcm.platform.qa.domain.RagContracts.*;
import cn.tcm.platform.qa.infrastructure.*;
import cn.tcm.platform.qa.infrastructure.RetrievalClient.Binding;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.util.*;

/** Query orchestration for Q3. No transaction or database lock spans a network call. */
@Service
public class RetrievalService {
    public record Signal(String channel,String artifactId,String metricName,Double rawMetric,int rank){}
    public record Candidate(RagEvidenceSnapshot evidence,String context,List<Signal> signals,double score){}
    public record Result(String generation,String configHash,List<String> unavailable,List<Candidate> candidates){}
    private record Head(long id,String generation,String hash,long version,long catalog){}
    private record Entry(long revision,String channel,String key,long snapshot){}
    private record Name(long resource,long revision,String type,String canonical,String matched){}
    private final JdbcTemplate db;
    private final ContentSupport auth;
    private final RagEligibility eligibility;
    private final IndexReadFence fence;
    private final RetrievalClient client;
    private final String namespace;
    public RetrievalService(JdbcTemplate db,ContentSupport auth,RagEligibility eligibility,IndexReadFence fence,
                            RetrievalClient client,IndexRedisProperties props){
        this.db=db;this.auth=auth;this.eligibility=eligibility;this.fence=fence;this.client=client;
        namespace=props.namespace();
    }
    private Head head(){
        var rows=db.query("""
            SELECT g.id,g.generation,g.config_hash,h.lock_version,h.catalog_version
            FROM rag_index_head h JOIN rag_index_generations g ON g.id=h.active_generation_id
            WHERE h.id=1 AND g.status='ACTIVE' AND JSON_UNQUOTE(JSON_EXTRACT(g.config,'$.namespace'))=?
            """,(r,i)->new Head(r.getLong(1),r.getString(2),r.getString(3),r.getLong(4),r.getLong(5)),namespace);
        return rows.isEmpty()?null:rows.get(0);
    }
    private List<Name> names(String question){
        return db.query("""
            SELECT r.id,n.revision_id,n.knowledge_type,n.canonical_name,m.label
            FROM content_resources r JOIN knowledge_revision_names n ON n.revision_id=r.published_revision_id
            JOIN (SELECT revision_id,canonical_name AS label FROM knowledge_revision_names
                  UNION SELECT revision_id,alias FROM knowledge_revision_aliases) m ON m.revision_id=n.revision_id
            WHERE r.visibility_status='PUBLISHED' AND m.label<>'' AND LOCATE(m.label,?)>0
            ORDER BY CHAR_LENGTH(m.label) DESC,(m.label=n.canonical_name) DESC,r.id,m.label LIMIT 100
            """,(r,i)->new Name(r.getLong(1),r.getLong(2),r.getString(3),r.getString(4),r.getString(5)),question);
    }
    private Map<String,Entry> catalog(Head h){
        Map<String,Entry> entries=new LinkedHashMap<>();
        db.query("""
            SELECT a.id,a.revision_id,a.channel,a.storage_key,a.snapshot_id
            FROM rag_index_targets t JOIN rag_index_artifacts a ON a.id IN (t.vector_artifact_id,t.graph_artifact_id)
            WHERE t.generation_id=? AND a.generation_id=t.generation_id AND a.snapshot_id=t.desired_snapshot_id
              AND t.state='READY' AND a.status='READY' AND a.revision_id=t.revision_id ORDER BY a.id
            """,r->{entries.put(r.getString(1),new Entry(r.getLong(2),r.getString(3),r.getString(4),r.getLong(5)));},h.id);
        return entries;
    }
    private static class Match {
        final RagEvidenceSnapshot evidence;
        String context;
        final Map<String,Signal> signals=new LinkedHashMap<>();
        Match(RagEvidenceSnapshot evidence){this.evidence=evidence;context=evidence.quoteText();}
        double score(){return signals.values().stream().mapToDouble(s->1.0/(60+s.rank())).sum();}
    }
    private static Match add(Map<String,Match> matches,RagEvidenceSnapshot e,Signal s){
        var match=matches.computeIfAbsent(e.revisionId()+":"+e.evidenceId(),k->new Match(e));
        match.signals.putIfAbsent(s.channel(),s);
        return match;
    }
    public Result retrieve(long actor,String question,int topK){
        auth.require(actor,"qa:ask");
        if(question==null||question.isBlank()||question.codePointCount(0,question.length())>4000||topK<1||topK>50)
            throw ApiException.invalid("检索问题或数量无效");
        var matches=new LinkedHashMap<String,Match>();
        var unavailable=new LinkedHashSet<String>();
        var h=head();
        var seen=new HashSet<Long>();
        Name anchor=null;
        int rank=0;
        for(var name:names(question)){
            if(!seen.add(name.revision))continue;
            var evidence=eligibility.eligible(List.of(name.revision)).get(name.revision);
            if(evidence==null)continue;
            if(anchor==null)anchor=name;
            for(var e:evidence){
                add(matches,e,new Signal("STRUCTURED",null,name.canonical.equals(name.matched)?"canonical":"alias",null,++rank));
                if(rank>=50)break;
            }
            if(rank>=50)break;
        }
        if(h==null)unavailable.addAll(List.of("VECTOR","GRAPH"));
        else{
            var entries=catalog(h);
            for(String channel:List.of("VECTOR","GRAPH")){
                String template=null;
                Map<String,String> parameters=Map.of();
                if(channel.equals("GRAPH")){
                    if(anchor==null||(!"FORMULA".equals(anchor.type)&&anchor.matched.equals(question.strip()))){
                        if(question.length()>160)continue;
                        template="NAME_LOOKUP";parameters=Map.of("canonicalName",question.strip());
                    }else{
                        template="FORMULA".equals(anchor.type)?"FORMULA_INGREDIENTS":"RELATED_KNOWLEDGE";
                        parameters=Map.of("resourceId",Long.toString(anchor.resource));
                    }
                }
                var request=new Retrieval(1,h.generation,h.hash,question,List.of(channel),Math.min(50,topK*3),template,parameters);
                remote(h,entries,request,matches,unavailable);
            }
        }
        auth.require(actor,"qa:ask");
        if(!Objects.equals(h,head()))throw ApiException.conflict("检索代次或目录已更新，请重试");
        var candidates=new ArrayList<Candidate>();
        var ordered=matches.values().stream().sorted(Comparator.comparingDouble(Match::score).reversed()
            .thenComparing(m->m.evidence.evidenceId())).toList();
        for(var m:ordered){
            long revision=Long.parseLong(m.evidence.revisionId());
            if(!eligibility.eligible(List.of(revision)).getOrDefault(revision,List.of()).contains(m.evidence))continue;
            if(m.signals.values().stream().anyMatch(s->s.artifactId()!=null&&!fence.canRead(Long.parseLong(s.artifactId()),h.hash)))continue;
            candidates.add(new Candidate(m.evidence,m.context,List.copyOf(m.signals.values()),m.score()));
            if(candidates.size()==topK)break;
        }
        return new Result(h==null?null:h.generation,h==null?null:h.hash,List.copyOf(unavailable),List.copyOf(candidates));
    }
    private void remote(Head h,Map<String,Entry> entries,Retrieval q,Map<String,Match> matches,Set<String> unavailable){
        String channel=q.channels().get(0);
        var bindings=entries.entrySet().stream().filter(e->channel.equals(e.getValue().channel))
            .map(e->new Binding(e.getKey(),e.getValue().key)).toList();
        if(bindings.isEmpty()){unavailable.add(channel);return;}
        var hits=new ArrayList<RetrievalHit>();
        try{
            for(int i=0;i<bindings.size();i+=4096){
                var result=client.fetch(q,bindings.subList(i,Math.min(bindings.size(),i+4096)));
                if(!h.generation.equals(result.generation())||!h.hash.equals(result.configHash()))throw new IllegalStateException();
                hits.addAll(result.hits());
            }
        }catch(IllegalArgumentException|IllegalStateException ex){unavailable.add(channel);return;}
        if(channel.equals("VECTOR"))hits.sort(Comparator.comparing(RetrievalHit::rawMetric,Comparator.nullsLast(Double::compare)));
        int rank=0;
        for(var hit:hits){
            var entry=entries.get(hit.artifactId());
            if(entry==null||!channel.equals(hit.channel())||!channel.equals(entry.channel)
                ||!Long.toString(entry.revision).equals(hit.revisionId())||!fence.canRead(Long.parseLong(hit.artifactId()),h.hash))continue;
            var evidence=eligibility.eligible(List.of(entry.revision)).getOrDefault(entry.revision,List.of());
            for(var e:evidence){
                if(!e.evidenceId().equals(hit.evidenceId())||hit.segmentId()!=null&&!hit.segmentId().equals(e.segmentId()))continue;
                var manifest=fence.parse(db.queryForMap("SELECT manifest FROM rag_index_snapshots WHERE id=?",entry.snapshot).get("manifest"));
                String context=verify(hit,q,e,manifest);
                if(context==null)continue;
                var m=add(matches,e,new Signal(channel,hit.artifactId(),hit.metricName(),hit.rawMetric(),++rank));
                if(channel.equals("GRAPH")||m.signals.size()==1)m.context=context;
            }
            if(rank>=q.topK())break;
        }
    }
    private String verify(RetrievalHit hit,Retrieval q,RagEvidenceSnapshot e,JsonNode manifest){
        if(hit.channel().equals("VECTOR")){
            if(!"cosine_distance".equals(hit.metricName())||hit.rawMetric()==null||!Double.isFinite(hit.rawMetric())
                ||hit.rawMetric() < -0.00001||hit.rawMetric()>2.00001)return null;
            for(var c:manifest.path("chunks"))
                if(e.evidenceId().equals(c.path("evidenceId").asText())&&hit.quoteHash().equals(c.path("quoteHash").asText())
                    &&e.quoteHash().equals(c.path("parentQuoteHash").asText())&&hit.text().equals(c.path("text").asText()))
                    return c.path("text").asText();
        }else if(q.templateId().equals(hit.metricName())&&e.quoteHash().equals(hit.quoteHash())){
            if(q.templateId().equals("NAME_LOOKUP")){
                for(var n:manifest.path("nodes")){
                    if(!e.revisionId().equals(n.path("revisionId").asText())||!hit.text().equals(n.path("canonicalName").asText()))continue;
                    String label=q.parameters().get("canonicalName");
                    if(label.equals(hit.text()))return e.quoteText();
                    for(var alias:n.path("aliases"))if(label.equals(alias.asText()))return e.quoteText();
                }
            }else if(e.resourceId().equals(q.parameters().get("resourceId"))){
                for(var fact:manifest.path("facts")){
                    if(!hit.text().equals(fact.path("factKey").asText())||!e.evidenceId().equals(fact.path("evidenceId").asText()))continue;
                    if(q.templateId().equals("FORMULA_INGREDIENTS")&&!"CONTAINS".equals(fact.path("relationType").asText()))continue;
                    for(var c:manifest.path("chunks"))if(hit.text().equals(c.path("factKey").asText(null)))return c.path("text").asText();
                }
            }
        }
        return null;
    }
}
