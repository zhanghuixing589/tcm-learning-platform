package cn.tcm.platform.science.infrastructure;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.source.infrastructure.SourceReadingData;
import org.springframework.stereotype.Repository;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;

@Repository
public class ScienceRepository {
    private final ContentSupport c;
    private final SourceReadingData data;
    private final cn.tcm.platform.identity.application.ProfessionalAuthorizationService professional;
    public ScienceRepository(ContentSupport c,SourceReadingData data,cn.tcm.platform.identity.application.ProfessionalAuthorizationService professional){this.c=c;this.data=data;this.professional=professional;}
    public ContentSupport support(){return c;}
    public void requireSubmit(long actor){
        if(!"ACTIVE".equals(c.row("SELECT status FROM sys_users WHERE id=? FOR UPDATE",actor).get("status")))throw ApiException.unauthorized();
        c.require(actor,"science:submit");
    }
    public Map<String,Object> owned(long actor,long id,boolean lock){
        var resource=c.row("SELECT * FROM science_resources WHERE id=?"+(lock?" FOR UPDATE":""),id);
        if(number(resource.get("submitted_by"))!=actor)throw ApiException.missing();
        return resource;
    }
    public void require(long actor,String permission){c.require(actor,permission);if(c.count("SELECT COUNT(*) FROM sys_users WHERE id=? AND status='ACTIVE'",actor)!=1)throw ApiException.unauthorized();}
    public boolean privileged(long actor,long resource,long revision){
        if(c.count("SELECT COUNT(*) FROM science_resources WHERE id=? AND submitted_by=?",resource,actor)>0)return true;
        if(c.has(actor,"science:review")&&c.count("SELECT COUNT(*) FROM review_tasks t LEFT JOIN science_cases sc ON sc.id=t.science_case_id LEFT JOIN science_publication_events se ON se.id=sc.takedown_event_id WHERE t.science_revision_id=? AND t.science_review_type IN ('OPERATIONS','TAKEDOWN') AND t.submitted_by<>? AND (se.actor_id IS NULL OR se.actor_id<>?)",revision,actor,actor)>0)return true;
        return professional.canTarget(actor,"SCIENCE",revision);
    }
    public Map<String,Object> revision(long actor,long resource,Long requested){
        var r=c.row("SELECT * FROM science_resources WHERE id=?",resource);long current=number(r.get("current_revision_id"));
        long chosen=requested!=null?requested:privileged(actor,resource,current)?current:r.get("published_revision_id")==null?current:number(r.get("published_revision_id"));
        var v=c.row("SELECT v.*,r.publication_state FROM science_revisions v JOIN science_resources r ON r.id=v.resource_id WHERE v.resource_id=? AND v.id=?",resource,chosen);
        if(!privileged(actor,resource,chosen)&&c.count("SELECT COUNT(*) FROM science_resources r JOIN science_revisions v ON v.id=r.published_revision_id WHERE r.id=? AND v.id=? AND "+ScienceVisibility.publicSql("r","v"),resource,chosen)!=1)throw ApiException.missing();return v;
    }
    public Map<String,Object> readable(long actor,long resource,Long requested,boolean download){var v=revision(actor,resource,requested);if(!privileged(actor,resource,number(v.get("id")))&&!Boolean.TRUE.equals(((Map<?,?>)data.decoded(v.get("rights"),Map.of())).get(download?"publicDownloadAllowed":"publicReadingAllowed")))throw ApiException.missing();return v;}
    public Map<String,Object> view(long actor,long resource){var v=revision(actor,resource,null);return viewRevision(actor,resource,number(v.get("id")));}
    public Map<String,Object> viewRevision(long actor,long resource,long revision){
        var r=c.row("SELECT * FROM science_resources WHERE id=?",resource);var v=revision(actor,resource,revision);
        var processing=c.db.queryForList("SELECT p.* FROM science_revision_processing b JOIN file_processing_products p ON p.id=b.product_id WHERE b.revision_id=?",revision);
        boolean privateAccess=privileged(actor,resource,revision);Map<?,?> rights=(Map<?,?>)data.decoded(v.get("rights"),Map.of());
        return map("id",sid(r.get("id")),"originSourceId",actor==number(r.get("submitted_by"))?sid(r.get("origin_source_id")):null,"revisionId",sid(v.get("id")),"versionNo",v.get("version_no"),"title",v.get("title"),"fileId",privateAccess?sid(v.get("file_id")):null,"metadata",data.decoded(v.get("metadata"),Map.of()),"rights",rights,"submittedBy",sid(r.get("submitted_by")),"reviewState",v.get("review_state"),"professionalState",v.get("professional_state"),"publicationState",r.get("publication_state"),"publishedRevisionId",sid(r.get("published_revision_id")),"currentRevisionId",privateAccess?sid(r.get("current_revision_id")):null,"lockVersion",r.get("lock_version"),"catalogKind",r.get("catalog_kind"),"catalogConfig",data.decoded(r.get("catalog_config"),Map.of()),"sortOrder",r.get("sort_order"),"featured",r.get("featured"),"productId",processing.isEmpty()?null:sid(processing.get(0).get("id")),"processingState",processing.isEmpty()?"NOT_STARTED":processing.get(0).get("status"),"systemRiskLevel",v.get("system_risk_level"),"riskLevel",v.get("risk_level"),"riskBasis",privateAccess?v.get("risk_basis"):null,"riskRuleVersion",v.get("risk_rule_version"),"exemptionReason",privateAccess?v.get("exemption_reason"):null,"requiredDomainIds",data.decoded(v.get("required_domain_ids"),List.of()),"access",map("read",privateAccess||Boolean.TRUE.equals(rights.get("publicReadingAllowed")),"download",privateAccess||Boolean.TRUE.equals(rights.get("publicDownloadAllowed"))),"reviews",privateAccess?c.db.queryForList("SELECT id,science_review_type AS purpose,status,lock_version AS lockVersion,reviewer_id AS reviewerId,review_note AS reviewNote,reviewed_at AS reviewedAt FROM review_tasks WHERE science_revision_id=? ORDER BY id",revision).stream().map(t->map("id",sid(t.get("id")),"purpose",t.get("purpose"),"status",t.get("status"),"lockVersion",t.get("lockVersion"),"reviewerId",sid(t.get("reviewerId")),"reviewNote",t.get("reviewNote"),"reviewedAt",utc(t.get("reviewedAt")))).toList():List.of(),"publicationEvents",privateAccess?c.db.queryForList("SELECT id,revision_id,actor_id,action,reason,basis,category,impact_scope,created_at FROM science_publication_events WHERE resource_id=? ORDER BY id DESC",resource).stream().map(e->map("id",sid(e.get("id")),"revisionId",sid(e.get("revision_id")),"actorId",sid(e.get("actor_id")),"action",e.get("action"),"reason",e.get("reason"),"basis",e.get("basis"),"category",e.get("category"),"impactScope",data.decoded(e.get("impact_scope"),List.of()),"createdAt",utc(e.get("created_at")))).toList():List.of(),"currentTakedownEventId",privateAccess?sid(r.get("current_takedown_event_id")):null);
    }
    public long newTask(Map<String,Object> v,String purpose,Long caseId){int round=c.db.queryForObject("SELECT COALESCE(MAX(science_round),-1)+1 FROM review_tasks WHERE science_revision_id=? AND science_review_type=?",Integer.class,v.get("id"),purpose);return c.insert("INSERT INTO review_tasks(science_revision_id,science_review_type,science_case_id,science_round,science_basis_hash,submitted_by,professional_state) VALUES(?,?,?,?,?,?,?)",v.get("id"),purpose,caseId,round,v.get("review_basis_hash"),v.get("submitted_by"),Set.of("OPERATIONS","TAKEDOWN").contains(purpose)?"NOT_REQUIRED":"PENDING");}
    public void notify(long user,long resource,String key,String kind,String title,String body){c.db.update("INSERT INTO user_notifications(user_id,event_key,kind,title,body,science_resource_id,relative_path) VALUES(?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE id=id",user,key,kind,title,body,resource,"/science/resources/"+resource);}
}
