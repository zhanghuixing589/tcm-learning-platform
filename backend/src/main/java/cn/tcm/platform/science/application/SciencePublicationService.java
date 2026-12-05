package cn.tcm.platform.science.application;

import cn.tcm.platform.science.infrastructure.ScienceRepository;
import cn.tcm.platform.source.application.SourceService;
import cn.tcm.platform.source.infrastructure.ReadingProductAccess;

import cn.tcm.platform.common.*;
import cn.tcm.platform.identity.application.ProfessionalAuthorizationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;

@Service
public class SciencePublicationService {
    private final ScienceRepository repo;private final ScienceRiskPolicy policy;private final ProfessionalAuthorizationService professional;private final ReadingProductAccess products;private final SourceService sources;
    public SciencePublicationService(ScienceRepository repo,ScienceRiskPolicy policy,ProfessionalAuthorizationService professional,ReadingProductAccess products,SourceService sources){this.repo=repo;this.policy=policy;this.professional=professional;this.products=products;this.sources=sources;}
    public record Version(String revisionId,Integer lockVersion){}
    public record Takedown(String revisionId,Integer lockVersion,String reason,String basis,String category,List<String> impactScope){}
    public record SharedRisk(String revisionId,String reason,String basis,String category,List<String> sourceDocumentIds,List<String> scienceRevisionIds){}
    private Map<String,Object> resource(long actor,long id){
        var users=new TreeSet<Long>(repo.support().db.queryForList("SELECT DISTINCT t.reviewer_id FROM review_tasks t JOIN science_revisions v ON v.id=t.science_revision_id WHERE v.resource_id=? AND t.reviewer_id IS NOT NULL",Long.class,id));users.add(actor);
        for(long user:users)if(user==actor)professional.lockActor(user);else repo.support().row("SELECT id FROM sys_users WHERE id=? FOR UPDATE",user);
        repo.require(actor,"science:publish");var resource=repo.support().row("SELECT * FROM science_resources WHERE id=? FOR UPDATE",id);
        if(!users.containsAll(repo.support().db.queryForList("SELECT DISTINCT t.reviewer_id FROM review_tasks t JOIN science_revisions v ON v.id=t.science_revision_id WHERE v.resource_id=? AND t.reviewer_id IS NOT NULL",Long.class,id)))throw ApiException.conflict("审核参与者已变化，请刷新后重新执行");
        return resource;
    }
    public void ready(Map<String,Object> r,Map<String,Object> v,boolean current){
        var c=repo.support();if(Objects.equals(r.get("rights_revoked_revision_id"),v.get("id")))throw ApiException.conflict("The author revoked this published use; a new authorized revision is required");if(current&&number(r.get("current_revision_id"))!=number(v.get("id")))throw ApiException.conflict("只能发布当前已审核修订");
        if(!"APPROVED".equals(v.get("review_state")))throw ApiException.conflict("科普版本尚未通过运营审核");policy.checkFrozen(v);products.edition(number(v.get("id")));
        if(!Set.of("LOW","GENERAL","HIGH").contains(Objects.toString(v.get("risk_level"),"")))throw ApiException.conflict("风险尚无法确认，必须明确风险并完成相应审核后才能发布");
        var rights=policy.rights(v);if(!ScienceRiskPolicy.declared(rights))throw ApiException.conflict("缺少有效的科普用途授权声明");
        if(c.count("SELECT COUNT(*) FROM review_tasks WHERE science_revision_id=? AND science_review_type='OPERATIONS' AND status='APPROVED'",v.get("id"))==0)throw ApiException.conflict("缺少运营审核决定");
        if(c.count("SELECT COUNT(*) FROM science_cases WHERE revision_id=? AND status IN ('OPEN','IN_REVIEW')",v.get("id"))>0)throw ApiException.conflict("专业争议或下架复核尚未完成");
        if(c.count("SELECT COUNT(*) FROM file_risk_impacts WHERE science_revision_id=?",v.get("id"))>0)throw ApiException.conflict("共享文件风险尚未处理");
        if("NOT_REQUIRED".equals(v.get("professional_state"))){if(!"LOW".equals(v.get("risk_level"))||!"LOW".equals(v.get("system_risk_level"))||v.get("risk_assessed_by")==null||v.get("exemption_reason")==null||!ScienceRiskPolicy.VERSION.equals(v.get("risk_rule_version")))throw ApiException.conflict("低风险免复核记录无效");}
        else if("APPROVED".equals(v.get("professional_state"))){
            var needed=professional.domains(v.get("required_domain_ids"));if(needed.isEmpty())throw ApiException.conflict("缺少冻结必审主题");
            for(String domain:needed){var opinions=c.db.queryForList("SELECT t.*,p.basis_hash,p.rule_version FROM science_professional_opinions p JOIN review_tasks t ON t.id=p.review_task_id LEFT JOIN science_cases sc ON sc.id=t.science_case_id WHERE p.revision_id=? AND p.domain_id=? AND p.outcome='APPROVED' AND t.status='APPROVED' AND (t.science_case_id IS NULL OR sc.status='RESOLVED' AND sc.outcome='APPROVED' AND t.id>=sc.review_task_floor) ORDER BY p.id DESC",v.get("id"),id(domain));
                if(opinions.isEmpty()||!policy.snapshotMatches(opinions.get(0))||!professional.canTask(number(opinions.get(0).get("reviewer_id")),opinions.get(0)))throw ApiException.conflict("专业结论或当前操作授权无效，须重新复核");
                professional.requireConfirmed(number(opinions.get(0).get("reviewer_id")),opinions.get(0));
                if(!Objects.equals(v.get("review_basis_hash"),opinions.get(0).get("science_basis_hash"))||!Objects.equals(v.get("review_basis_hash"),opinions.get(0).get("basis_hash"))||!Objects.equals(v.get("risk_rule_version"),opinions.get(0).get("rule_version")))throw ApiException.conflict("专业结论不匹配当前版本和审核依据");
            }
        }else throw ApiException.conflict("科普内容仍需专业复核，或存在错误、缺证和争议");
    }
    private long event(long actor,Map<String,Object> r,long revision,String action,String key,String reason,String basis,String category,List<String> scope){return repo.support().insert("INSERT INTO science_publication_events(resource_id,revision_id,actor_id,action,command_key,reason,basis,category,impact_scope) VALUES(?,?,?,?,?,?,?,?,?)",r.get("id"),revision,actor,action,key,reason,basis,category,new com.fasterxml.jackson.databind.ObjectMapper().valueToTree(scope).toString());}
    private boolean replay(long actor,long resource,long revision,String key,String state){var rows=repo.support().db.queryForList("SELECT e.actor_id,e.revision_id,r.publication_state,r.published_revision_id FROM science_publication_events e JOIN science_resources r ON r.id=e.resource_id WHERE e.command_key=? AND e.resource_id=?",key,resource);if(rows.isEmpty())return false;var e=rows.get(0);if(number(e.get("actor_id"))!=actor||number(e.get("revision_id"))!=revision||!state.equals(e.get("publication_state"))||number(e.get("published_revision_id"))!=revision)throw ApiException.conflict("该发布命令已失效，不能恢复旧状态");return true;}
    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED) public Map<String,Object> publish(long actor,long resource,Version input){
        var r=resource(actor,resource);long revision=id(input.revisionId());if(number(r.get("submitted_by"))==actor)throw new ApiException(403,"SELF_REVIEW_FORBIDDEN","不能发布本人投稿");if(input.lockVersion()==null)throw ApiException.invalid("缺少版本号");
        String key="science-publish:"+resource+":"+input.lockVersion();if(replay(actor,resource,revision,key,"PUBLISHED"))return repo.viewRevision(actor,resource,revision);
        if(number(r.get("lock_version"))!=input.lockVersion())throw ApiException.conflict("发布状态已变化，请刷新");if("SUSPENDED".equals(r.get("publication_state"))&&Objects.equals(r.get("published_revision_id"),revision))throw ApiException.conflict("同一版本恢复须通过下架复核入口");
        var v=repo.support().row("SELECT * FROM science_revisions WHERE resource_id=? AND id=? FOR UPDATE",resource,revision);ready(r,v,true);
        if("PUBLISHED".equals(r.get("publication_state"))&&Objects.equals(r.get("published_revision_id"),revision))return repo.viewRevision(actor,resource,revision);
        long event=event(actor,r,revision,"PUBLISH",key,"显式发布","运营审核、内容风险、用途授权和专业结论重新校验通过","OPERATIONS",List.of("READ","DOWNLOAD"));
        repo.support().db.update("UPDATE science_resources SET published_revision_id=?,publication_state='PUBLISHED',current_takedown_event_id=NULL,lock_version=lock_version+1 WHERE id=?",revision,resource);
        repo.notify(number(r.get("submitted_by")),resource,"science-publish:"+event,"SCIENCE_PUBLISHED","科普资源已发布","当前审核版本已正式发布");repo.support().audit(actor,"SCIENCE_PUBLISH","SCIENCE",resource);return repo.viewRevision(actor,resource,revision);
    }
    public long suspend(long actor,Map<String,Object> r,long revision,String reason,String basis,String category,List<String> scope,String key){
        long event=event(actor,r,revision,"TAKEDOWN",key,text(reason,4000,true),text(basis,10000,true),category,scope);
        repo.support().db.update("UPDATE science_resources SET publication_state='SUSPENDED',current_takedown_event_id=?,lock_version=lock_version+1 WHERE id=?",event,r.get("id"));
        repo.notify(number(r.get("submitted_by")),number(r.get("id")),"science-takedown:"+event,"SCIENCE_TAKEDOWN","科普资源已下架",reason+"\n处理依据："+basis+"\n影响范围："+String.join("、",scope)+"；可针对本次下架申请复核");repo.support().audit(actor,"SCIENCE_TAKEDOWN","SCIENCE",number(r.get("id")));return event;
    }
    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED) public Map<String,Object> takedown(long actor,long resource,Takedown input){
        var r=resource(actor,resource);long revision=id(input.revisionId());if(input.lockVersion()==null)throw ApiException.invalid("缺少版本号");String category=Objects.toString(input.category(),"OPERATIONS");if(!Set.of("OPERATIONS","MEDICAL","COPYRIGHT","FILE").contains(category))throw ApiException.invalid("下架原因类型不正确");
        if(number(r.get("lock_version"))!=input.lockVersion()||!"PUBLISHED".equals(r.get("publication_state"))||number(r.get("published_revision_id"))!=revision)throw ApiException.conflict("发布版本或状态已变化");
        List<String> scope=input.impactScope()==null?List.of("READ","DOWNLOAD"):input.impactScope();if(scope.isEmpty()||!Set.of("READ","DOWNLOAD").containsAll(scope))throw ApiException.invalid("下架影响范围不正确");
        suspend(actor,r,revision,input.reason(),input.basis(),category,scope,"science-takedown:"+resource+":"+input.lockVersion());return repo.viewRevision(actor,resource,revision);
    }
    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED) public Map<String,Object> restore(long actor,long resource,Version input){
        var r=resource(actor,resource);if(number(r.get("submitted_by"))==actor)throw new ApiException(403,"SELF_REVIEW_FORBIDDEN","不能恢复本人投稿的发布");long revision=id(input.revisionId());if(input.lockVersion()==null||number(r.get("lock_version"))!=input.lockVersion()||!"SUSPENDED".equals(r.get("publication_state"))||number(r.get("published_revision_id"))!=revision)throw ApiException.conflict("下架事件或资源版本已经变化");
        var resolved=repo.support().row("SELECT * FROM science_cases WHERE takedown_event_id=? AND status='RESOLVED' AND outcome='RESTORE_ALLOWED' ORDER BY id DESC LIMIT 1",r.get("current_takedown_event_id"));
        var v=repo.support().row("SELECT * FROM science_revisions WHERE id=? FOR UPDATE",revision);ready(r,v,false);
        for(var t:repo.support().db.queryForList("SELECT * FROM review_tasks WHERE science_case_id=?",resolved.get("id")))if("TAKEDOWN_MEDICAL".equals(t.get("science_review_type"))){
            if(!policy.snapshotMatches(t)||!professional.canTask(number(t.get("reviewer_id")),t))throw ApiException.conflict("医学复核授权已失效，不能恢复");
            professional.requireConfirmed(number(t.get("reviewer_id")),t);
        }
        long event=event(actor,r,revision,"RESTORE","science-restore:"+resource+":"+input.lockVersion(),"经独立复核允许恢复",Objects.toString(resolved.get("resolution"),""),"OPERATIONS",List.of("READ","DOWNLOAD"));
        repo.support().db.update("UPDATE science_resources SET publication_state='PUBLISHED',current_takedown_event_id=NULL,lock_version=lock_version+1 WHERE id=?",resource);
        repo.notify(number(r.get("submitted_by")),resource,"science-restore:"+event,"SCIENCE_RESTORED","科普资源已恢复","已重新校验版本、授权及必要专业结论后恢复发布");repo.support().audit(actor,"SCIENCE_RESTORE","SCIENCE",resource);return repo.viewRevision(actor,resource,revision);
    }
    @Transactional public Map<String,Object> sharedRisk(long actor,long resource,SharedRisk input){
        professional.lockActor(actor);var r=repo.support().row("SELECT * FROM science_resources WHERE id=? FOR UPDATE",resource);var v=repo.revision(actor,resource,id(input.revisionId()));
        if(!Set.of("MEDICAL","COPYRIGHT","FILE").contains(Objects.toString(input.category(),"")))throw ApiException.invalid("共享风险须指明医学、版权或文件依据");
        if("MEDICAL".equals(input.category()))professional.requireTarget(actor,"SCIENCE",number(v.get("id")));else repo.require(actor,"science:publish");
        String reason=text(input.reason(),1000,true),basis=text(input.basis(),10000,true);var records=new ArrayList<String>();
        var sourceIds=input.sourceDocumentIds()==null?List.<String>of():input.sourceDocumentIds();var revisionIds=input.scienceRevisionIds()==null?List.<String>of():input.scienceRevisionIds();if(sourceIds.size()+revisionIds.size()==0||sourceIds.size()+revisionIds.size()>50)throw ApiException.invalid("请明确50个以内受影响业务对象");
        for(String target:new TreeSet<>(sourceIds)){var d=repo.support().row("SELECT * FROM source_documents WHERE id=? AND file_id=?",id(target),v.get("file_id"));professional.requireTarget(actor,"SOURCE",number(d.get("id")));sources.suspend(actor,number(d.get("id")),reason);long impact=repo.support().insert("INSERT INTO file_risk_impacts(file_id,document_id,reason,basis,recorded_by,status,impact_scope) VALUES(?,?,?,?,?,'RESOLVED',JSON_ARRAY('SOURCE','KNOWLEDGE','RAG'))",v.get("file_id"),id(target),reason,basis,actor);records.add(Long.toString(impact));}
        for(String target:new TreeSet<>(revisionIds)){var sv=repo.support().row("SELECT * FROM science_revisions WHERE id=? AND file_id=?",id(target),v.get("file_id"));repo.require(actor,"science:publish");var sr=repo.support().row("SELECT * FROM science_resources WHERE id=? FOR UPDATE",sv.get("resource_id"));Long event=null;if("PUBLISHED".equals(sr.get("publication_state"))&&Objects.equals(sr.get("published_revision_id"),sv.get("id")))event=suspend(actor,sr,number(sv.get("id")),reason,basis,input.category(),List.of("READ","DOWNLOAD"),"shared-risk:"+sr.get("id")+":"+sr.get("lock_version"));long impact=repo.support().insert("INSERT INTO file_risk_impacts(file_id,science_revision_id,reason,basis,science_event_id,recorded_by,status,impact_scope) VALUES(?,?,?,?,?,?,'RESOLVED',JSON_ARRAY('READ','DOWNLOAD'))",v.get("file_id"),id(target),reason,basis,event,actor);records.add(Long.toString(impact));}
        repo.support().audit(actor,"SCIENCE_SHARED_RISK","SCIENCE",resource);return map("impactIds",records);
    }
    public record Revoke(String revisionId,Integer lockVersion,String reason,String basis){}
    @Transactional public Map<String,Object> revokeRights(long actor,long resource,Revoke input){
        professional.lockActor(actor);var r=repo.owned(actor,resource,true);long revision=id(input.revisionId());if(input.lockVersion()==null||number(r.get("lock_version"))!=input.lockVersion()||r.get("published_revision_id")==null||number(r.get("published_revision_id"))!=revision)throw ApiException.conflict("Published revision or rights version changed");
        repo.support().db.update("UPDATE science_resources SET rights_revoked_revision_id=? WHERE id=?",revision,resource);
        suspend(actor,r,revision,"Author withdrew public-use authorization: "+text(input.reason(),1000,true),text(input.basis(),10000,true),"COPYRIGHT",List.of("READ","DOWNLOAD"),"science-rights-revoke:"+resource+":"+input.lockVersion());
        repo.support().audit(actor,"SCIENCE_RIGHTS_REVOKE","SCIENCE",resource);return repo.viewRevision(actor,resource,revision);
    }

}
