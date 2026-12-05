package cn.tcm.platform.science.application;

import cn.tcm.platform.science.domain.ScienceRiskRules;
import cn.tcm.platform.source.domain.SourceHash;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.source.infrastructure.SourceReadingData;
import org.springframework.stereotype.Service;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;

/** Deterministic conservative screening; the operator still reads and classifies the frozen content. */
@Service
public class ScienceRiskPolicy {
    public static final String VERSION=ScienceRiskRules.VERSION;
    private final ContentSupport c;private final SourceReadingData data;
    public ScienceRiskPolicy(ContentSupport c,SourceReadingData data){this.c=c;this.data=data;}
    public static String hash(String value){return SourceHash.hash(value.getBytes(StandardCharsets.UTF_8));}
    public static boolean medicalText(String value){return ScienceRiskRules.medicalText(value);}
    public boolean snapshotMatches(Map<String,Object> task){
        var snapshot=data.tree(task.get("authorization_snapshot"));if(!Objects.toString(task.get("reviewer_id"),"").equals(snapshot.path("reviewerId").asText())||!snapshot.path("grants").isArray()||snapshot.path("grants").isEmpty())return false;
        for(var grant:snapshot.path("grants"))if(c.count("SELECT COUNT(*) FROM professional_authorizations WHERE id=? AND user_id=? AND lock_version=? AND operation='SCIENCE_REVIEW'",grant.path("id").asText(),task.get("reviewer_id"),grant.path("lockVersion").asInt(-1))!=1)return false;return true;
    }
    public String contentHash(Map<String,Object> v){var f=c.row("SELECT sha256 FROM file_objects WHERE id=?",v.get("file_id"));return hash(f.get("sha256")+"\n"+v.get("title")+"\n"+Objects.toString(v.get("metadata"),"{}")+"\n"+v.get("rights"));}
    public String text(Map<String,Object> v){
        var out=new StringBuilder(v.get("title").toString()).append('\n').append(Objects.toString(v.get("metadata"),""));
        for(var b:c.db.queryForList("SELECT b.body FROM science_revision_processing sp JOIN file_processing_products p ON p.id=sp.product_id JOIN source_reading_blocks b ON b.edition_id=p.reading_edition_id WHERE sp.revision_id=? ORDER BY b.unit_id,b.block_no",v.get("id")))out.append('\n').append(b.get("body"));return out.toString();
    }
    public String classify(Map<String,Object> v){
        String text=text(v);
        String preliminary=ScienceRiskRules.classify(text,List.of(),false);
        if(!"UNKNOWN".equals(preliminary))return preliminary;
        var keywords=new ArrayList<String>();
        for(var d:c.db.queryForList("SELECT keywords FROM professional_domains WHERE active=1"))for(var keyword:data.tree(d.get("keywords")))keywords.add(keyword.asText());
        String keywordRisk=ScienceRiskRules.classify(text,keywords,false);
        if(!"UNKNOWN".equals(keywordRisk))return keywordRisk;
        var products=c.db.queryForList("SELECT e.capabilities,e.overall_outcome FROM science_revision_processing sp JOIN file_processing_products p ON p.id=sp.product_id AND p.status='SUCCEEDED' JOIN source_reading_editions e ON e.id=p.reading_edition_id AND e.status='READY' WHERE sp.revision_id=?",v.get("id"));
        boolean selectable=!products.isEmpty()&&"SUCCEEDED".equals(products.get(0).get("overall_outcome"))&&data.tree(products.get(0).get("capabilities")).path("textSelectable").asBoolean();
        return ScienceRiskRules.classify(text,keywords,selectable);
    }
    public static boolean declared(Map<String,Object> rights){return ScienceRiskRules.declared(rights);}
    @SuppressWarnings("unchecked") public Map<String,Object> rights(Map<String,Object> v){return (Map<String,Object>)data.decoded(v.get("rights"),Map.of());}
    public void checkFrozen(Map<String,Object> v){if(!Objects.equals(contentHash(v),v.get("content_fingerprint")))throw ApiException.conflict("科普内容或审核依据已经变化，必须生成新版本重审");}
}
