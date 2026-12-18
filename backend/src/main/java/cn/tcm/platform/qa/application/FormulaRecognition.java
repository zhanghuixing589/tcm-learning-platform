package cn.tcm.platform.qa.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.knowledge.application.RagEligibility;
import cn.tcm.platform.knowledge.domain.RagEvidenceSnapshot;
import cn.tcm.platform.qa.domain.IndexManifest;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/** Stateless confirmation binds each original position to a current herb revision. */
@Service
public class FormulaRecognition {
    public record Herb(String resourceId,String revisionId,String name){}
    public record Token(int position,String name,String dose,String state,List<Herb> options){}
    public record Parse(String fingerprint,List<Token> items){}
    public record Ingredient(Herb herb,String role,String doseText,RagEvidenceSnapshot evidence,boolean canRead){}
    public record Match(String resourceId,String revisionId,String name,double score,List<Ingredient> matched,
                        List<Ingredient> missing,List<Herb> extra,String explanation){}
    public record Result(String algorithm,List<Token> items,List<Match> candidates,String notice){}
    private record Row(String id,String revision,String name,Herb herb,String role,String dose,String evidence){}
    private static final String NUMBER="(?:[0-9０-９]+(?:[.．][0-9０-９]+)?|[零〇一二三四五六七八九十百两半]+)";
    private static final String UNIT="(?:毫克|千克|公斤|克|mg|kg|g|毫升|ml|升|钱|两|分|枚|片|个|粒|根|包)";
    private static final Pattern DOSE=Pattern.compile("(?iu)^(.+?)\\s*("+NUMBER+"\\s*"+UNIT+")$");
    private final ContentSupport content;
    private final RagEligibility eligibility;
    private final ObjectMapper json;
    public FormulaRecognition(ContentSupport content,RagEligibility eligibility,ObjectMapper json){
        this.content=content;this.eligibility=eligibility;this.json=json;
    }
    private static String normalize(String value){
        return Normalizer.normalize(value,Normalizer.Form.NFKC).strip().toLowerCase(Locale.ROOT);
    }
    static List<String> tokenize(String text){
        if(text==null||text.isBlank()||text.codePointCount(0,text.length())>4000)throw ApiException.invalid("请输入 1 至 4000 字的药材文本");
        var tokens=new ArrayList<String>();
        for(String part:text.strip().split("[,，;；、。\\r\\n]+")){
            String cleaned=part.strip().replaceAll("(?iu)\\h+(?="+NUMBER+"\\h*"+UNIT+"(?:\\h|$))","")
                .replaceAll("(?iu)(?<=[0-9０-９零〇一二三四五六七八九十百两半])\\h+(?="+UNIT+"(?:\\h|$))","");
            for(String token:cleaned.split("\\h+"))if(!token.isBlank())tokens.add(token);
        }
        if(tokens.isEmpty()||tokens.size()>100)throw ApiException.invalid("一次请确认 1 至 100 项药材");
        return tokens;
    }
    @Transactional(readOnly=true,isolation=Isolation.READ_COMMITTED)
    public Parse parse(long actor,String text){
        content.require(actor,"qa:ask");
        var tokens=tokenize(text);
        var dictionary=new HashMap<String,Map<String,Herb>>();
        content.db.query("""
            SELECT r.id,n.revision_id,n.canonical_name,a.alias
            FROM content_resources r JOIN knowledge_revision_names n ON n.revision_id=r.published_revision_id
            LEFT JOIN knowledge_revision_aliases a ON a.revision_id=n.revision_id
            WHERE n.knowledge_type='HERB' AND r.visibility_status='PUBLISHED' ORDER BY r.id
            """,r->{
                var herb=new Herb(r.getString(1),r.getString(2),r.getString(3));
                for(String label:new String[]{herb.name,r.getString(4)})if(label!=null)
                    dictionary.computeIfAbsent(normalize(label),k->new LinkedHashMap<>()).put(herb.revisionId,herb);
            });
        var items=new ArrayList<Token>();
        var eligible=new HashMap<String,Boolean>();
        for(String token:tokens){
            String name=token,dose=null;
            var matcher=DOSE.matcher(token);
            if(!dictionary.containsKey(normalize(token))&&matcher.matches()){
                name=matcher.group(1);dose=matcher.group(2);
            }
            var options=dictionary.getOrDefault(normalize(name),Map.of()).values().stream()
                .filter(h->eligible.computeIfAbsent(h.revisionId,id->!eligibility.eligible(List.of(Long.parseLong(id))).isEmpty())).toList();
            items.add(new Token(items.size(),name,dose,options.isEmpty()?"UNKNOWN":options.size()==1?"UNIQUE":"AMBIGUOUS",options));
        }
        return new Parse(IndexManifest.hash(json.valueToTree(items)),List.copyOf(items));
    }
    @Transactional(readOnly=true,isolation=Isolation.READ_COMMITTED)
    public Result match(long actor,String text,String fingerprint,List<String> choices){
        var parsed=parse(actor,text);
        if(!parsed.fingerprint.equals(fingerprint))throw ApiException.conflict("药材版本或输入已变化，请重新解析");
        if(choices==null||choices.size()!=parsed.items.size())throw ApiException.invalid("请逐项确认药材");
        var selected=new LinkedHashMap<String,Herb>();
        for(var item:parsed.items){
            var herb=item.options.stream().filter(h->h.revisionId.equals(choices.get(item.position))).findFirst()
                .orElseThrow(()->ApiException.conflict("请修正未识别项并从候选中确认药材"));
            selected.put(herb.resourceId,herb);
        }
        var placeholders=String.join(",",Collections.nCopies(selected.size(),"?"));
        var rows=content.db.query("""
            SELECT f.id,n.revision_id,n.canonical_name,i.herb_resource_id,i.herb_revision_id,h.canonical_name,
                   i.role,COALESCE(NULLIF(i.dose_text,''),CONCAT(i.dose_value,i.dose_unit)),i.evidence_id
            FROM content_resources f JOIN knowledge_revision_names n ON n.revision_id=f.published_revision_id
            JOIN formula_ingredients i ON i.formula_revision_id=n.revision_id
            LEFT JOIN knowledge_revision_names h ON h.revision_id=i.herb_revision_id AND h.knowledge_type='HERB'
            WHERE n.knowledge_type='FORMULA' AND f.visibility_status='PUBLISHED'
              AND EXISTS (SELECT 1 FROM formula_ingredients x WHERE x.formula_revision_id=n.revision_id
                  AND x.herb_resource_id IN (%s))
            ORDER BY f.id,i.sort_order,i.id
            """.formatted(placeholders),(r,i)->new Row(r.getString(1),r.getString(2),r.getString(3),
                new Herb(r.getString(4),r.getString(5),r.getString(6)),r.getString(7),r.getString(8),r.getString(9)),
                selected.keySet().stream().map(Long::valueOf).toArray());
        var groups=new LinkedHashMap<String,List<Row>>();
        for(var row:rows)groups.computeIfAbsent(row.revision,k->new ArrayList<>()).add(row);
        var matches=new ArrayList<Match>();
        for(var group:groups.values()){
            try{matches.add(candidate(group,selected));}
            catch(IllegalStateException rejected){/* Never score a partially eligible formula. */}
        }
        matches.sort(Comparator.comparingDouble(Match::score).reversed()
            .thenComparing(Comparator.comparingInt((Match m)->m.matched.size()).reversed())
            .thenComparingLong(m->Long.parseLong(m.resourceId)));
        if(!parsed.equals(parse(actor,text)))throw ApiException.conflict("确认期间药材已变化，请重新解析");
        return new Result("JACCARD_V1",parsed.items,matches.stream().limit(50).toList(),
            "仅供方剂组成学习。得分表示药材集合重合程度，不代表诊断概率或用药建议。");
    }
    private Match candidate(List<Row> rows,Map<String,Herb> selected){
        var first=rows.get(0);
        long revision=Long.parseLong(first.revision);
        var references=eligibility.require(revision);
        var matched=new ArrayList<Ingredient>();
        var missing=new ArrayList<Ingredient>();
        var seen=new HashSet<String>();
        for(var row:rows){
            var evidence=references.stream().filter(e->e.evidenceId().equals(row.evidence)&&e.resourceId().equals(row.id))
                .findFirst().orElseThrow(IllegalStateException::new);
            if(row.herb.name==null)throw new IllegalStateException();
            var herb=eligibility.require(Long.parseLong(row.herb.revisionId)).get(0);
            if(!herb.resourceId().equals(row.herb.resourceId))throw new IllegalStateException();
            if(!seen.add(row.herb.resourceId))continue;
            var item=new Ingredient(row.herb,row.role,row.dose,evidence,
                content.count("SELECT COUNT(*) FROM source_documents WHERE id=? AND public_reading_allowed=1 AND reviewed_reading_edition_id=?",evidence.documentId(),evidence.readingEditionId())==1);
            (selected.containsKey(row.herb.resourceId)?matched:missing).add(item);
        }
        var extra=selected.values().stream().filter(h->!seen.contains(h.resourceId)).toList();
        double score=(double)matched.size()/(seen.size()+extra.size());
        return new Match(first.id,first.revision,first.name,score,List.copyOf(matched),List.copyOf(missing),extra,
            "与“"+first.name+"”所列 "+seen.size()+" 味药材重合 "+matched.size()+" 味，未输入 "+missing.size()
            +" 味，另外输入 "+extra.size()+" 味。剂量未参与匹配，请对照各项原文学习。");
    }
}
