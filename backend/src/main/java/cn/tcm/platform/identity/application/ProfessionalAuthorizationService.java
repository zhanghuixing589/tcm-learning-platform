package cn.tcm.platform.identity.application;


import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;

/** One scope gate for admission, pre-review, private reads and formal decisions. */
@Service
public class ProfessionalAuthorizationService {
    private final ContentSupport c;
    private final ObjectMapper json;
    private final Clock clock;
    public ProfessionalAuthorizationService(ContentSupport c,ObjectMapper json,Clock clock){this.c=c;this.json=json;this.clock=clock;}
    public record DomainInput(String code,String name,List<String> keywords,boolean active,Integer expectedVersion){}
    public record GrantInput(String userId,String domainId,String operation,Instant startsAt,Instant expiresAt,
                             String status,String evidence,String reason,Integer expectedVersion){}
    public record ClassificationInput(List<String> domainIds,int lockVersion,String note){}
    private ApiException forbidden(){return new ApiException(403,"PROFESSIONAL_SCOPE_REQUIRED","缺少有效的专业操作与主题范围授权");}
    private void admin(long actor){
        if(c.count("SELECT COUNT(*) FROM sys_user_roles ur JOIN sys_roles r ON r.id=ur.role_id JOIN sys_users u ON u.id=ur.user_id WHERE ur.user_id=? AND r.code='ADMIN' AND u.status='ACTIVE'",actor)==0)throw forbidden();
        c.require(actor,"system:role:manage");
    }
    public void lockActor(long actor){var u=c.row("SELECT status FROM sys_users WHERE id=? FOR UPDATE",actor);if(!"ACTIVE".equals(u.get("status")))throw forbidden();}
    private String encode(Object value){try{return json.writeValueAsString(value);}catch(Exception e){throw new IllegalStateException(e);}}
    public List<String> domains(Object value){
        if(value==null)return List.of();try{var n=json.readTree(value.toString());if(!n.isArray())throw new IllegalArgumentException();var out=new ArrayList<String>();for(var x:n)out.add(x.asText());return out;}catch(Exception e){throw ApiException.conflict("专业范围数据损坏，请联系管理员");}
    }
    public List<Map<String,Object>> domainList(long actor,boolean all){if(all)admin(actor);return c.db.queryForList("SELECT * FROM professional_domains"+(all?"":" WHERE active=1")+" ORDER BY id").stream().map(this::domainView).toList();}
    // D41 is a contributor-facing directory, separate from historical authorization scopes.
    private static final List<String> SUBMISSION_DOMAIN_CODES=List.of("tcm-basic-theory","tcm-clinical-foundations","tcm-formula-science","tcm-diagnostics","tcm-internal-medicine","tcm-external-medicine","tcm-orthopedics","tcm-gynecology","tcm-pediatrics","tcm-five-senses","tcm-acupuncture-tuina","tcm-materia-medica");
    public List<Map<String,Object>> submissionDomains(long actor){
        if(c.count("SELECT COUNT(*) FROM sys_users WHERE id=? AND status='ACTIVE'",actor)!=1)throw ApiException.unauthorized();
        String slots=String.join(",",Collections.nCopies(SUBMISSION_DOMAIN_CODES.size(),"?"));
        var rows=c.db.queryForList("SELECT * FROM professional_domains WHERE active=1 AND code IN ("+slots+")",SUBMISSION_DOMAIN_CODES.toArray());
        var byCode=new HashMap<String,Map<String,Object>>();for(var row:rows)byCode.put(row.get("code").toString(),row);
        return SUBMISSION_DOMAIN_CODES.stream().map(byCode::get).filter(Objects::nonNull).map(this::domainView).toList();
    }
    private Map<String,Object> domainView(Map<String,Object> d){return map("id",sid(d.get("id")),"code",d.get("code"),"name",d.get("name"),"keywords",domains(d.get("keywords")),"active",Boolean.TRUE.equals(d.get("active"))||d.get("active") instanceof Number n&&n.intValue()!=0,"lockVersion",d.get("lock_version"));}
    @Transactional public Map<String,Object> saveDomain(long actor,Long domain,DomainInput input){
        lockActor(actor);admin(actor);String code=text(input.code(),64,true),name=text(input.name(),100,true);
        if(!code.matches("[a-zA-Z0-9][a-zA-Z0-9_-]{0,63}")||input.keywords()==null||input.keywords().size()>100)throw ApiException.invalid("领域代码或初判关键词不正确");
        var words=input.keywords().stream().map(x->text(x,100,true)).distinct().toList();
        try{
            if(domain==null)domain=c.insert("INSERT INTO professional_domains(code,name,keywords,active) VALUES(?,?,?,?)",code,name,encode(words),input.active());
            else {var old=c.row("SELECT * FROM professional_domains WHERE id=? FOR UPDATE",domain);if(input.expectedVersion()==null||number(old.get("lock_version"))!=input.expectedVersion())throw ApiException.conflict("专业领域已更新，请刷新");c.db.update("UPDATE professional_domains SET code=?,name=?,keywords=?,active=?,lock_version=lock_version+1 WHERE id=?",code,name,encode(words),input.active(),domain);}
        }catch(DuplicateKeyException e){throw ApiException.conflict("专业领域代码或名称已存在");}
        c.audit(actor,"PROFESSIONAL_DOMAIN_SAVE","PROFESSIONAL_DOMAIN",domain);return domainView(c.row("SELECT * FROM professional_domains WHERE id=?",domain));
    }
    private Map<String,Object> grantView(Map<String,Object> g){return map("id",sid(g.get("id")),"userId",sid(g.get("user_id")),"domainId",sid(g.get("domain_id")),"operation",g.get("operation"),"startsAt",utc(g.get("starts_at")),"expiresAt",utc(g.get("expires_at")),"status",g.get("status"),"evidence",g.get("evidence"),"verifiedBy",sid(g.get("verified_by")),"reason",g.get("reason"),"lockVersion",g.get("lock_version"));}
    public List<Map<String,Object>> grants(long actor,long user){admin(actor);return c.db.queryForList("SELECT * FROM professional_authorizations WHERE user_id=? ORDER BY id",user).stream().map(this::grantView).toList();}
    @Transactional public Map<String,Object> saveGrant(long actor,Long grant,GrantInput input){
        long user=id(input.userId()),domain=id(input.domainId());if(actor==user)throw new ApiException(403,"SELF_AUTHORIZATION_FORBIDDEN","不能核验或授予自己的专业资格");
        // Same user lock order as role management. A committed revocation wins before a decision.
        Map<String,Object> target=null;
        for(long u:new TreeSet<>(List.of(actor,user))){var locked=c.row("SELECT status FROM sys_users WHERE id=? FOR UPDATE",u);if(u==user)target=locked;}admin(actor);
        if(grant==null||"ACTIVE".equals(input.status())){
            if(!"ACTIVE".equals(target.get("status")))throw ApiException.conflict("停用账号不能新增或启用专业授权");
            if(c.count("SELECT COUNT(*) FROM sys_user_roles ur JOIN sys_roles r ON r.id=ur.role_id WHERE ur.user_id=? AND r.code='PROFESSIONAL_REVIEWER'",user)==0)throw ApiException.invalid("请先授予专业审核员角色");
        }
        if(!Set.of("SOURCE_ADMISSION","KNOWLEDGE_REVIEW","SCIENCE_REVIEW").contains(Objects.toString(input.operation(),""))||!Set.of("ACTIVE","SUSPENDED","REVOKED").contains(Objects.toString(input.status(),"")))throw ApiException.invalid("专业操作或授权状态不正确");
        if(input.startsAt()==null||input.expiresAt()==null||!input.startsAt().isBefore(input.expiresAt()))throw ApiException.invalid("请填写有效的授权起止时间");
        String evidence=text(input.evidence(),4000,true),reason=text(input.reason(),1000,false);
        if(!"ACTIVE".equals(input.status())&&(reason==null||reason.isBlank()))reason="管理员停止授权";
        var d=c.row("SELECT * FROM professional_domains WHERE id=? FOR SHARE",domain);if((grant==null||"ACTIVE".equals(input.status()))&&!Boolean.TRUE.equals(d.get("active"))&&!(d.get("active") instanceof Number n&&n.intValue()!=0))throw ApiException.invalid("专业领域已停用");
        try{
            if(grant==null)grant=c.insert("INSERT INTO professional_authorizations(user_id,domain_id,operation,starts_at,expires_at,status,evidence,verified_by,reason) VALUES(?,?,?,?,?,?,?,?,?)",user,domain,input.operation(),LocalDateTime.ofInstant(input.startsAt(),ZoneOffset.UTC),LocalDateTime.ofInstant(input.expiresAt(),ZoneOffset.UTC),input.status(),evidence,actor,Objects.toString(reason,""));
            else{var old=c.row("SELECT * FROM professional_authorizations WHERE id=? FOR UPDATE",grant);if(number(old.get("user_id"))!=user||number(old.get("domain_id"))!=domain||!old.get("operation").equals(input.operation()))throw ApiException.invalid("授权对象与操作不可修改，请新建对应授权");if(input.expectedVersion()==null||number(old.get("lock_version"))!=input.expectedVersion())throw ApiException.conflict("专业授权已更新，请刷新");c.db.update("UPDATE professional_authorizations SET starts_at=?,expires_at=?,status=?,evidence=?,verified_by=?,reason=?,lock_version=lock_version+1 WHERE id=?",LocalDateTime.ofInstant(input.startsAt(),ZoneOffset.UTC),LocalDateTime.ofInstant(input.expiresAt(),ZoneOffset.UTC),input.status(),evidence,actor,Objects.toString(reason,""),grant);}
        }catch(DuplicateKeyException e){throw ApiException.conflict("该主题及操作已有授权，请更新现有授权");}
        c.db.update("""
            INSERT INTO user_notifications(user_id,event_key,kind,title,body,relative_path)
            SELECT user_id,CONCAT('professional:',id,':',lock_version),'ROLE_CHANGED','专业授权已更新',
                   '请核对当前授权范围及有效期。','/account?section=qualification'
            FROM professional_authorizations WHERE id=?
            """,grant);
        c.audit(actor,"PROFESSIONAL_AUTHORIZATION_SAVE","PROFESSIONAL_AUTHORIZATION",grant);return grantView(c.row("SELECT * FROM professional_authorizations WHERE id=?",grant));
    }
    private String op(Map<String,Object> task){return task.get("science_revision_id")!=null?"SCIENCE_REVIEW":task.get("document_id")!=null?"SOURCE_ADMISSION":"KNOWLEDGE_REVIEW";}
    private String permission(String operation){return operation.equals("SCIENCE_REVIEW")?"science:professional:review":operation.equals("SOURCE_ADMISSION")?"source:review":"knowledge:review";}
    private String nowSql(){return "'"+DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS").withZone(ZoneOffset.UTC).format(clock.instant())+"'";}
    /** Safe generated SQL contains only long IDs, constant operation codes and a Clock timestamp. */
    public String taskScopeSql(long actor,String alias,String operation){
        String valid="g.user_id="+actor+" AND g.operation='"+operation+"' AND g.status='ACTIVE' AND g.starts_at<="+nowSql()+" AND g.expires_at>"+nowSql()+" AND pd.active=1";
        return scienceScope(actor,alias,operation)+"EXISTS(SELECT 1 FROM sys_users pu JOIN sys_user_roles ur ON ur.user_id=pu.id JOIN sys_role_permissions rp ON rp.role_id=ur.role_id JOIN sys_permissions p ON p.id=rp.permission_id WHERE pu.id="+actor+" AND pu.status='ACTIVE' AND p.code='"+permission(operation)+"') AND "+alias+".submitted_by<>"+actor+" AND "+alias+".professional_state IN ('PENDING','CONFIRMED') AND EXISTS(SELECT 1 FROM professional_authorizations g JOIN professional_domains pd ON pd.id=g.domain_id WHERE "+valid+") AND NOT EXISTS(SELECT 1 FROM JSON_TABLE(CASE WHEN "+alias+".professional_state='CONFIRMED' THEN COALESCE("+alias+".required_domain_ids,JSON_ARRAY()) ELSE JSON_MERGE_PRESERVE(COALESCE("+alias+".system_domain_ids,JSON_ARRAY()),COALESCE("+alias+".supplement_domain_ids,JSON_ARRAY())) END,'$[*]' COLUMNS(domain_id BIGINT PATH '$')) needed WHERE NOT EXISTS(SELECT 1 FROM professional_authorizations g JOIN professional_domains pd ON pd.id=g.domain_id WHERE "+valid+" AND g.domain_id=needed.domain_id))";
    }
    private String scienceScope(long actor,String a,String operation){
        if(!operation.equals("SCIENCE_REVIEW"))return "";
        return a+".science_review_type IN ('PROFESSIONAL','DISPUTE','TAKEDOWN_MEDICAL') AND NOT EXISTS(SELECT 1 FROM science_revisions sv WHERE sv.id="+a+".science_revision_id AND sv.risk_assessed_by="+actor+") AND NOT EXISTS(SELECT 1 FROM review_tasks so WHERE so.science_revision_id="+a+".science_revision_id AND so.science_review_type='OPERATIONS' AND so.reviewer_id="+actor+") AND NOT EXISTS(SELECT 1 FROM science_cases sc LEFT JOIN science_publication_events se ON se.id=sc.takedown_event_id WHERE sc.id="+a+".science_case_id AND (se.actor_id="+actor+" OR EXISTS(SELECT 1 FROM science_professional_opinions po JOIN review_tasks ot ON ot.id=po.review_task_id WHERE po.revision_id="+a+".science_revision_id AND (ot.science_case_id IS NULL OR ot.science_case_id="+a+".science_case_id AND ot.id<>"+a+".id) AND po.reviewer_id="+actor+"))) AND ";
    }
    public boolean canTask(long actor,Map<String,Object> task){return c.count("SELECT COUNT(*) FROM review_tasks t WHERE t.id=? AND "+taskScopeSql(actor,"t",op(task)),task.get("id"))>0;}
    public void requireTask(long actor,Map<String,Object> task){if(!canTask(actor,task))throw forbidden();}
    public void requireScienceAssignment(long actor,long revision,long caseId,List<String> domainIds){
        snapshot(actor,"SCIENCE_REVIEW",domainIds,true);
        if(c.count("SELECT COUNT(*) FROM science_revisions v WHERE v.id=? AND (v.submitted_by=? OR v.risk_assessed_by=?)",revision,actor,actor)>0
            ||c.count("SELECT COUNT(*) FROM review_tasks WHERE science_revision_id=? AND science_review_type='OPERATIONS' AND reviewer_id=?",revision,actor)>0
            ||c.count("SELECT COUNT(*) FROM science_professional_opinions p JOIN review_tasks t ON t.id=p.review_task_id WHERE p.revision_id=? AND p.reviewer_id=? AND (t.science_case_id IS NULL OR t.science_case_id=?)",revision,actor,caseId)>0)throw forbidden();
    }
    public String targetScopeSql(long actor,String field,String target,String operation){
        if(!Set.of("document_id","revision_id","proposal_id","science_revision_id").contains(field))throw new IllegalArgumentException();
        return "EXISTS(SELECT 1 FROM review_tasks pt WHERE pt."+field+"="+target+" AND "+taskScopeSql(actor,"pt",operation)+")";
    }
    public boolean canTarget(long actor,String kind,long target){String field=switch(kind){case "SOURCE"->"document_id";case "REVISION"->"revision_id";case "PROPOSAL"->"proposal_id";case "SCIENCE"->"science_revision_id";default->throw ApiException.invalid("专业目标类型不正确");};return c.count("SELECT COUNT(*) FROM review_tasks t WHERE t."+field+"=? AND "+taskScopeSql(actor,"t",kind.equals("SCIENCE")?"SCIENCE_REVIEW":kind.equals("SOURCE")?"SOURCE_ADMISSION":"KNOWLEDGE_REVIEW"),target)>0;}
    public void requireTarget(long actor,String kind,long target){if(!canTarget(actor,kind,target))throw forbidden();}
    /** Called in the submit transaction; frozen submitted text, not subsequent draft changes. */
    public void initialize(String kind,long target,String frozenText){
        String field=switch(kind){case "SOURCE"->"document_id";case "REVISION"->"revision_id";case "PROPOSAL"->"proposal_id";case "SCIENCE"->"science_revision_id";default->throw new IllegalArgumentException();};
        String content=Objects.toString(frozenText,"").toLowerCase(Locale.ROOT);var ids=new ArrayList<String>();
        for(var d:c.db.queryForList("SELECT * FROM professional_domains WHERE active=1 ORDER BY id"))if(domains(d.get("keywords")).stream().anyMatch(k->content.contains(k.toLowerCase(Locale.ROOT))))ids.add(sid(d.get("id")));
        c.db.update("UPDATE review_tasks SET professional_state='PENDING',system_domain_ids=?,supplement_domain_ids=JSON_ARRAY() WHERE "+field+"=? AND status='PENDING'"+(kind.equals("SCIENCE")?" AND science_review_type<>'OPERATIONS' AND professional_state='PENDING'":""),encode(ids),target);
    }
    public Map<String,Object> classification(long actor,String kind,long target){
        if(kind.equals("SCIENCE_TASK")){var t=c.row("SELECT * FROM review_tasks WHERE id=? AND science_revision_id IS NOT NULL",target);if(number(t.get("submitted_by"))!=actor)requireTask(actor,t);return classificationView(t);}

        String field=switch(kind){case "SOURCE"->"document_id";case "REVISION"->"revision_id";case "PROPOSAL"->"proposal_id";case "SCIENCE"->"science_revision_id";default->throw ApiException.invalid("专业目标类型不正确");};
        var rows=c.db.queryForList("SELECT * FROM review_tasks WHERE "+field+"=? ORDER BY id DESC LIMIT 1",target);if(rows.isEmpty())throw ApiException.missing();var t=rows.get(0);if(number(t.get("submitted_by"))!=actor)requireTask(actor,t);return classificationView(t);
    }
    public Map<String,Object> classificationView(Map<String,Object> t){var names=new LinkedHashMap<String,Object>();var ids=new TreeSet<>(domains(t.get("system_domain_ids")));ids.addAll(domains(t.get("supplement_domain_ids")));ids.addAll(domains(t.get("required_domain_ids")));for(String value:ids)for(var d:c.db.queryForList("SELECT name FROM professional_domains WHERE id=?",id(value)))names.put(value,d.get("name"));return map("domainNames",names,"taskId",sid(t.get("id")),"state",t.get("professional_state"),"systemDomainIds",domains(t.get("system_domain_ids")),"supplementDomainIds",domains(t.get("supplement_domain_ids")),"requiredDomainIds",domains(t.get("required_domain_ids")),"confirmedBy",sid(t.get("professional_confirmed_by")),"note",t.get("professional_note"),"lockVersion",t.get("lock_version"));}
    private List<String> validateDomains(List<String> ids,boolean nonempty){if(ids==null||ids.size()>50||nonempty&&ids.isEmpty())throw ApiException.invalid("请选择有效的必审专业领域");var sorted=new TreeSet<Long>();for(String value:ids)sorted.add(id(value));for(long value:sorted)if(c.count("SELECT COUNT(*) FROM professional_domains WHERE id=? AND active=1",value)==0)throw ApiException.invalid("所选专业领域不存在或已停用");return sorted.stream().map(Object::toString).toList();}
    private void pending(Map<String,Object> t,int version){if(!"PENDING".equals(t.get("status"))||!"PENDING".equals(t.get("professional_state"))||number(t.get("lock_version"))!=version)throw ApiException.conflict("专业预审状态或版本已更新，请刷新");}
    @Transactional public Map<String,Object> supplement(long actor,long task,ClassificationInput input){var t=c.row("SELECT * FROM review_tasks WHERE id=? FOR UPDATE",task);if(number(t.get("submitted_by"))!=actor)throw ApiException.missing();c.require(actor,op(t).equals("SCIENCE_REVIEW")?"science:submit":permission(op(t)).replace(":review",":submit"));pending(t,input.lockVersion());var ids=validateDomains(input.domainIds(),false);String note=text(input.note(),1000,true);c.db.update("UPDATE review_tasks SET supplement_domain_ids=?,lock_version=lock_version+1 WHERE id=?",encode(ids),task);c.db.update("INSERT INTO review_events(review_task_id,actor_id,action,note) VALUES(?,?,'SCOPE_SUPPLEMENT',?)",task,actor,note);c.audit(actor,"PROFESSIONAL_SCOPE_SUPPLEMENT","REVIEW",task);return classificationView(c.row("SELECT * FROM review_tasks WHERE id=?",task));}
    @Transactional public Map<String,Object> confirm(long actor,long task,ClassificationInput input){lockActor(actor);var located=c.row("SELECT * FROM review_tasks WHERE id=?",task);if(located.get("science_revision_id")!=null)c.row("SELECT r.id FROM science_resources r JOIN science_revisions v ON v.resource_id=r.id WHERE v.id=? FOR UPDATE",located.get("science_revision_id"));var t=c.row("SELECT * FROM review_tasks WHERE id=? FOR UPDATE",task);requireTask(actor,t);pending(t,input.lockVersion());var ids=validateDomains(input.domainIds(),true);String note=text(input.note(),1000,true);var all=new TreeSet<String>(domains(t.get("system_domain_ids")));all.addAll(domains(t.get("supplement_domain_ids")));all.addAll(ids);snapshot(actor,op(t),all,true);freezeScienceScope(t,ids);c.db.update("UPDATE review_tasks SET professional_state='CONFIRMED',required_domain_ids=?,professional_confirmed_by=?,professional_note=?,lock_version=lock_version+1 WHERE id=?",encode(ids),actor,note,task);c.db.update("INSERT INTO review_events(review_task_id,actor_id,action,note) VALUES(?,?,'SCOPE_CONFIRM',?)",task,actor,note);c.audit(actor,"PROFESSIONAL_SCOPE_CONFIRM","REVIEW",task);return classificationView(c.row("SELECT * FROM review_tasks WHERE id=?",task));}
    private void freezeScienceScope(Map<String,Object> task,List<String> ids){
        if(task.get("science_revision_id")==null||!"PROFESSIONAL".equals(task.get("science_review_type")))return;
        var v=c.row("SELECT * FROM science_revisions WHERE id=? FOR UPDATE",task.get("science_revision_id"));var old=domains(v.get("required_domain_ids"));
        if(!old.isEmpty()&&!new TreeSet<>(old).equals(new TreeSet<>(ids)))throw ApiException.conflict("Frozen science themes require a new content revision");
        String hash=cn.tcm.platform.science.application.ScienceRiskPolicy.hash(v.get("content_fingerprint")+"|"+v.get("risk_level")+"|"+String.join(",",new TreeSet<>(ids))+"|"+cn.tcm.platform.science.application.ScienceRiskPolicy.VERSION);
        c.db.update("UPDATE science_revisions SET required_domain_ids=?,review_basis_hash=? WHERE id=?",encode(ids),hash,v.get("id"));
        c.db.update("UPDATE review_tasks SET science_basis_hash=? WHERE id=?",hash,task.get("id"));
    }
    private List<Map<String,Object>> snapshot(long actor,String operation,Collection<String> needed,boolean lock){
        c.require(actor,permission(operation));var out=new ArrayList<Map<String,Object>>();
        for(String value:new TreeSet<>(needed)){
            var rows=c.db.queryForList("SELECT g.*,pd.name AS domain_name FROM professional_domains pd JOIN professional_authorizations g ON g.domain_id=pd.id JOIN sys_users gu ON gu.id=g.user_id AND gu.status='ACTIVE' WHERE pd.id=? AND pd.active=1 AND g.user_id=? AND g.operation=? AND g.status='ACTIVE' AND g.starts_at<=? AND g.expires_at>?"+(lock?" FOR SHARE":""),id(value),actor,operation,LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC),LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC));
            if(rows.isEmpty())throw forbidden();var row=grantView(rows.get(0));row.put("domainName",rows.get(0).get("domain_name"));out.add(row);
        }return out;
    }
    public void requireConfirmed(long actor,Map<String,Object> task){requireTask(actor,task);if(!"CONFIRMED".equals(task.get("professional_state"))||domains(task.get("required_domain_ids")).isEmpty())throw ApiException.conflict("请先完成专业主题预审确认");snapshot(actor,op(task),domains(task.get("required_domain_ids")),true);}
    public void saveDecisionSnapshot(long actor,Map<String,Object> task,cn.tcm.platform.content.ReviewDtos.Decision input){
        requireConfirmed(actor,task);var required=domains(task.get("required_domain_ids"));
        var opinions=new LinkedHashMap<String,Object>();
        if(input.professionalOpinions()!=null)for(var opinion:input.professionalOpinions()){
            if(opinion==null||!required.contains(opinion.domainId())||opinions.containsKey(opinion.domainId())||!Set.of("APPROVED","REJECTED").contains(Objects.toString(opinion.decision(),"")))throw ApiException.invalid("专业分项意见的主题或结论不正确");
            if("APPROVED".equals(input.decision())&&!"APPROVED".equals(opinion.decision()))throw ApiException.conflict("存在阻断专业意见，不能整体批准");
            opinions.put(opinion.domainId(),map("decision",opinion.decision(),"note",text(opinion.note(),10000,true)));
        }
        if(required.size()==1&&opinions.isEmpty())opinions.put(required.get(0),map("decision",input.decision(),"note",text(input.note(),10000,true)));
        if("APPROVED".equals(input.decision())&&!opinions.keySet().containsAll(required))throw ApiException.conflict("请逐专业主题提交意见，缺少必审范围意见不能批准");
        var grants=snapshot(actor,op(task),required,true);
        c.db.update("UPDATE review_tasks SET authorization_snapshot=? WHERE id=?",encode(map("reviewerId",Long.toString(actor),"decidedAt",clock.instant().toString(),"requiredDomainIds",required,"opinions",opinions,"grants",grants)),task.get("id"));
    }
}
