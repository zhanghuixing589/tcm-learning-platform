package cn.tcm.platform.science.application;

import cn.tcm.platform.science.infrastructure.ScienceRepository;

import cn.tcm.platform.common.*;
import cn.tcm.platform.identity.application.ProfessionalAuthorizationService;
import cn.tcm.platform.source.infrastructure.SourceReadingData;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;

@Service
public class ScienceCaseService {
    private final ScienceRepository repo;private final ProfessionalAuthorizationService professional;private final SourceReadingData data;private final ScienceRiskPolicy policy;
    public ScienceCaseService(ScienceRepository repo,ProfessionalAuthorizationService professional,SourceReadingData data,ScienceRiskPolicy policy){this.repo=repo;this.professional=professional;this.data=data;this.policy=policy;}
    public record Request(String reason,List<String> evidence){}
    public record Assignment(String reviewerId,List<String> domainIds){}
    public record Coordination(int lockVersion,String basis,List<Assignment> assignments){}
    private List<String> evidence(List<String> refs){if(refs==null||refs.isEmpty()||refs.size()>50)throw ApiException.invalid("请提供50项以内的补充证据");return refs.stream().map(v->text(v,1500,true)).distinct().sorted().toList();}
    public Map<String,Object> detail(long actor,long caseId){
        var sc=repo.support().row("SELECT * FROM science_cases WHERE id=?",caseId);
        if(number(sc.get("requested_by"))!=actor&&!repo.support().has(actor,"science:review")&&!admin(actor)&&!professional.canTarget(actor,"SCIENCE",number(sc.get("revision_id"))))throw ApiException.missing();
        return map("id",sid(sc.get("id")),"resourceId",sid(sc.get("resource_id")),"revisionId",sid(sc.get("revision_id")),"type",sc.get("case_type"),"category",sc.get("category"),"takedownEventId",sid(sc.get("takedown_event_id")),"originalTaskId",sid(sc.get("original_task_id")),"requestedBy",sid(sc.get("requested_by")),"reason",sc.get("reason"),"evidence",data.decoded(sc.get("evidence"),List.of()),"requiredDomainIds",data.decoded(sc.get("required_domain_ids"),List.of()),"status",sc.get("status"),"outcome",sc.get("outcome"),"resolution",sc.get("resolution"),"lockVersion",sc.get("lock_version"),"tasks",repo.support().db.queryForList("SELECT id,status,reviewer_id,science_review_type,lock_version FROM review_tasks WHERE science_case_id=? ORDER BY id",caseId).stream().map(t->map("id",sid(t.get("id")),"status",t.get("status"),"reviewerId",sid(t.get("reviewer_id")),"purpose",t.get("science_review_type"),"lockVersion",t.get("lock_version"))).toList(),"originalOpinions",repo.support().db.queryForList("SELECT p.* FROM science_professional_opinions p WHERE p.review_task_id=? ORDER BY p.id",sc.get("original_task_id")).stream().map(p->map("id",sid(p.get("id")),"domainId",sid(p.get("domain_id")),"reviewerId",sid(p.get("reviewer_id")),"outcome",p.get("outcome"),"note",p.get("note"),"evidence",data.decoded(p.get("evidence"),List.of()),"basisHash",p.get("basis_hash"))).toList());
    }
    public List<Map<String,Object>> list(long actor){var c=repo.support();var ids=c.db.queryForList("SELECT id FROM science_cases WHERE requested_by=?"+(admin(actor)||c.has(actor,"science:review")?" OR 1=1":" OR revision_id IN (SELECT t.science_revision_id FROM review_tasks t WHERE "+professional.taskScopeSql(actor,"t","SCIENCE_REVIEW")+")")+" ORDER BY id DESC LIMIT 100",Long.class,actor);return ids.stream().map(id->detail(actor,id)).toList();}
    private boolean admin(long actor){return repo.support().count("SELECT COUNT(*) FROM sys_user_roles ur JOIN sys_roles r ON r.id=ur.role_id JOIN sys_users u ON u.id=ur.user_id WHERE ur.user_id=? AND r.code='ADMIN' AND u.status='ACTIVE'",actor)>0&&repo.support().has(actor,"system:role:manage");}
    @Transactional public Map<String,Object> request(long actor,long event,Request input){
        professional.lockActor(actor);var located=repo.support().row("SELECT * FROM science_publication_events WHERE id=? AND action='TAKEDOWN'",event);var r=repo.owned(actor,number(located.get("resource_id")),true);
        if(!"SUSPENDED".equals(r.get("publication_state"))||!Objects.equals(r.get("current_takedown_event_id"),event))throw ApiException.conflict("该下架事件已不是当前有效事件");
        String reason=text(input.reason(),4000,true);var refs=evidence(input.evidence());String hash=ScienceRiskPolicy.hash(data.encoded(refs));
        if(repo.support().count("SELECT COUNT(*) FROM science_cases WHERE takedown_event_id=? AND status IN ('OPEN','IN_REVIEW')",event)>0)throw ApiException.conflict("本次下架已有进行中的复核申请");
        if(repo.support().count("SELECT COUNT(*) FROM science_cases WHERE takedown_event_id=? AND evidence_hash=?",event,hash)>0)throw ApiException.conflict("再次申请必须提供新的补充证据");
        var previous=new HashSet<String>();for(var prior:repo.support().db.queryForList("SELECT evidence FROM science_cases WHERE takedown_event_id=?",event))previous.addAll(professional.domains(prior.get("evidence")));
        if(!previous.isEmpty()&&previous.containsAll(refs))throw ApiException.conflict("再次申请至少提供一项此前未提交的新证据");
        var v=repo.support().row("SELECT * FROM science_revisions WHERE id=?",located.get("revision_id"));boolean medical="MEDICAL".equals(located.get("category"));
        long caseId=repo.support().insert("INSERT INTO science_cases(resource_id,revision_id,case_type,category,takedown_event_id,requested_by,reason,evidence,evidence_hash,required_domain_ids) VALUES(?,?,'TAKEDOWN',?,?,?,?,?,?,?)",r.get("id"),v.get("id"),located.get("category"),event,actor,reason,data.encoded(refs),hash,data.encoded(professional.domains(v.get("required_domain_ids"))));
        long task=repo.newTask(v,medical?"TAKEDOWN_MEDICAL":"TAKEDOWN",caseId);if(medical)professional.initialize("SCIENCE",number(v.get("id")),policy.text(v)+"\n"+reason+"\n"+String.join("\n",refs));
        repo.support().audit(actor,"SCIENCE_TAKEDOWN_REVIEW_REQUEST","SCIENCE_CASE",caseId);repo.notify(actor,number(r.get("id")),"science-case-request:"+caseId,"SCIENCE_REVIEW_REQUESTED","下架复核申请已提交",reason);return detail(actor,caseId);
    }
    public long dispute(long actor,Map<String,Object> v,Map<String,Object> task,String reason,List<String> refs,List<String> domains){
        var existing=repo.support().db.queryForList("SELECT id FROM science_cases WHERE original_task_id=? AND case_type='DISPUTE'",Long.class,task.get("id"));if(!existing.isEmpty())return existing.get(0);
        long caseId=repo.support().insert("INSERT INTO science_cases(resource_id,revision_id,case_type,category,original_task_id,requested_by,reason,evidence,evidence_hash,required_domain_ids) VALUES(?,?,'DISPUTE','MEDICAL',?,?,?,?,?,?)",v.get("resource_id"),v.get("id"),task.get("id"),v.get("submitted_by"),reason,data.encoded(refs),ScienceRiskPolicy.hash(data.encoded(refs)),data.encoded(domains));
        repo.support().db.update("UPDATE science_revisions SET professional_state='DISPUTED' WHERE id=?",v.get("id"));
        for(Long admin:repo.support().db.queryForList("SELECT ur.user_id FROM sys_user_roles ur JOIN sys_roles r ON r.id=ur.role_id JOIN sys_users u ON u.id=ur.user_id WHERE r.code='ADMIN' AND u.status='ACTIVE'",Long.class))repo.notify(admin,number(v.get("resource_id")),"science-dispute:"+caseId,"SCIENCE_DISPUTE","专业争议待协调",reason+"；仅可安排独立专业复核，不可直接改写结论");
        repo.support().audit(actor,"SCIENCE_DISPUTE_OPEN","SCIENCE_CASE",caseId);return caseId;
    }
    @Transactional public Map<String,Object> coordinate(long actor,long caseId,Coordination input){
        if(input.assignments()==null||input.assignments().isEmpty()||input.assignments().size()>20)throw ApiException.invalid("请选择独立复核员及分工");var users=new TreeSet<Long>();users.add(actor);for(var a:input.assignments())users.add(id(a.reviewerId()));for(long user:users)professional.lockActor(user);if(!admin(actor))throw new ApiException(403,"FORBIDDEN","仅ADMIN可协调专业争议任务");
        var located=repo.support().row("SELECT * FROM science_cases WHERE id=?",caseId);repo.support().row("SELECT * FROM science_resources WHERE id=? FOR UPDATE",located.get("resource_id"));var sc=repo.support().row("SELECT * FROM science_cases WHERE id=? FOR UPDATE",caseId);
        if(!"DISPUTE".equals(sc.get("case_type"))||!"OPEN".equals(sc.get("status"))||number(sc.get("lock_version"))!=input.lockVersion())throw ApiException.conflict("争议状态或协调版本已变化");
        String basis=text(input.basis(),10000,true);var required=new TreeSet<>(professional.domains(sc.get("required_domain_ids")));var coverage=new TreeSet<String>();var distinct=new HashSet<Long>();var v=repo.support().row("SELECT * FROM science_revisions WHERE id=?",sc.get("revision_id"));
        for(var a:input.assignments()){
            long reviewer=id(a.reviewerId());if(!distinct.add(reviewer)||a.domainIds()==null||a.domainIds().isEmpty()||!required.containsAll(a.domainIds()))throw ApiException.invalid("复核员不得重复，分工须覆盖已冻结的争议主题");coverage.addAll(a.domainIds());
            professional.requireScienceAssignment(reviewer,number(v.get("id")),caseId,a.domainIds());
        }
        if(!coverage.equals(required)||required.size()>1&&distinct.size()<2)throw ApiException.conflict("相关主题尚未完全覆盖，跨主题冲突需要联合独立复核");
        repo.support().db.update("UPDATE review_tasks SET status='WITHDRAWN',lock_version=lock_version+1 WHERE science_case_id=? AND status='PENDING'",caseId);
        Long floor=null;
        for(var a:input.assignments()){
            long reviewer=id(a.reviewerId());
            long task=repo.newTask(v,"DISPUTE",caseId);if(floor==null)floor=task;repo.support().db.update("UPDATE review_tasks SET reviewer_id=?,professional_state='CONFIRMED',required_domain_ids=?,professional_note=? WHERE id=?",reviewer,data.encoded(new TreeSet<>(a.domainIds())),"沿用原版本冻结主题，协调分工；依据："+basis,task);
            var t=repo.support().row("SELECT * FROM review_tasks WHERE id=?",task);professional.requireTask(reviewer,t);repo.notify(reviewer,number(v.get("resource_id")),"science-case-assigned:"+task,"SCIENCE_REVIEW_ASSIGNED","独立专业复核任务已安排",basis);
        }
        if(!coverage.equals(required)||required.size()>1&&distinct.size()<2)throw ApiException.conflict("相关主题尚未完全覆盖，跨主题冲突需要联合独立复核");
        repo.support().db.update("UPDATE science_cases SET status='IN_REVIEW',coordinated_by=?,review_task_floor=?,lock_version=lock_version+1 WHERE id=?",actor,floor,caseId);repo.support().audit(actor,"SCIENCE_DISPUTE_COORDINATE","SCIENCE_CASE",caseId);return detail(actor,caseId);
    }
    @Transactional public Map<String,Object> referMedical(long actor,long caseId,String basis){
        professional.lockActor(actor);repo.require(actor,"science:review");var located=repo.support().row("SELECT * FROM science_cases WHERE id=?",caseId);repo.support().row("SELECT * FROM science_resources WHERE id=? FOR UPDATE",located.get("resource_id"));var sc=repo.support().row("SELECT * FROM science_cases WHERE id=? FOR UPDATE",caseId);
        if("MEDICAL".equals(sc.get("category")))return detail(actor,caseId);if(!"TAKEDOWN".equals(sc.get("case_type"))||!Set.of("OPEN","IN_REVIEW").contains(sc.get("status")))throw ApiException.conflict("复核申请已处理");var down=repo.support().row("SELECT * FROM science_publication_events WHERE id=?",sc.get("takedown_event_id"));if(number(down.get("actor_id"))==actor||number(sc.get("requested_by"))==actor)throw new ApiException(403,"SELF_REVIEW_FORBIDDEN","原下架人及投稿者不能复核本事件");
        for(var t:repo.support().db.queryForList("SELECT id FROM review_tasks WHERE science_case_id=? AND science_review_type='TAKEDOWN' AND status='PENDING' FOR UPDATE",caseId)){repo.support().db.update("UPDATE review_tasks SET status='WITHDRAWN',lock_version=lock_version+1 WHERE id=?",t.get("id"));repo.support().db.update("INSERT INTO review_events(review_task_id,actor_id,action,note) VALUES(?,?,'WITHDRAW',?)",t.get("id"),actor,"转医学专业复核："+text(basis,10000,true));}
        var v=repo.support().row("SELECT * FROM science_revisions WHERE id=?",sc.get("revision_id"));repo.newTask(v,"TAKEDOWN_MEDICAL",caseId);professional.initialize("SCIENCE",number(v.get("id")),policy.text(v)+"\n"+sc.get("reason"));repo.support().db.update("UPDATE science_cases SET category='MEDICAL',status='IN_REVIEW',lock_version=lock_version+1 WHERE id=?",caseId);repo.support().audit(actor,"SCIENCE_TAKEDOWN_MEDICAL_REFERRAL","SCIENCE_CASE",caseId);return detail(actor,caseId);
    }
    public void resolve(long actor,Map<String,Object> t,String outcome,String note){
        long caseId=number(t.get("science_case_id"));var sc=repo.support().row("SELECT * FROM science_cases WHERE id=? FOR UPDATE",caseId);if(!Set.of("OPEN","IN_REVIEW").contains(sc.get("status")))throw ApiException.conflict("复核申请已处理");
        if("DISPUTE".equals(sc.get("case_type"))){if("APPROVED".equals(outcome)&&repo.support().count("SELECT COUNT(*) FROM review_tasks WHERE science_case_id=? AND id>=? AND status<>'APPROVED'",caseId,sc.get("review_task_floor"))>0)return;repo.support().db.update("UPDATE science_revisions SET professional_state=? WHERE id=?","APPROVED".equals(outcome)?"APPROVED":"REJECTED",sc.get("revision_id"));note=repo.support().db.queryForList("SELECT review_note FROM review_tasks WHERE science_case_id=? AND review_note IS NOT NULL ORDER BY id",String.class,caseId).stream().reduce((a,b)->a+"\n"+b).orElse(note);}
        repo.support().db.update("UPDATE science_cases SET status='RESOLVED',outcome=?,resolution=?,resolved_at=UTC_TIMESTAMP(3),lock_version=lock_version+1 WHERE id=?",outcome,note,caseId);repo.support().db.update("UPDATE science_resources SET lock_version=lock_version+1 WHERE id=?",sc.get("resource_id"));
        repo.notify(number(sc.get("requested_by")),number(sc.get("resource_id")),"science-case-result:"+caseId,"SCIENCE_REVIEW_RESULT","科普复核结果",outcome+"\n"+note+"；允许恢复不代表已恢复发布");repo.support().audit(actor,"SCIENCE_CASE_RESOLVE","SCIENCE_CASE",caseId);
    }
}
