package cn.tcm.platform.learning;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.identity.application.ProfessionalAuthorizationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;

@Service
public class QuestionBank {
    private final ContentSupport c;
    private final ProfessionalAuthorizationService auth;
    QuestionBank(ContentSupport c, ProfessionalAuthorizationService auth) {
        this.c=c;
        this.auth=auth;
    }
    public record Input(String revisionId,String type,String stem,List<String> options,List<String> correct,String explanation) {}
    public record Decision(boolean approve,String note) {}
    static final String LIVE = " JOIN content_revisions k ON k.id=l.knowledge_revision_id JOIN content_resources r ON r.id=k.resource_id AND r.published_revision_id=k.id ";
    static final String BANK = """
        FROM question_profiles p JOIN content_revisions v ON v.id=p.revision_id
        JOIN content_resources q ON q.id=v.resource_id AND q.resource_type='QUESTION'
        JOIN question_knowledge_links l ON l.question_revision_id=v.id
        """;
    static final String ACTIVE = " q.visibility_status='PUBLISHED' AND q.published_revision_id=v.id AND v.revision_state='APPROVED' AND p.reviewer_id<>q.owner_id AND EXISTS(SELECT 1 FROM sys_users u WHERE u.id=q.owner_id AND u.status='ACTIVE') AND "+visible("r","k");
    static String key(int index){return Character.toString('A'+index);}
    static int offset(int page){
        if(page<1||page>1000000)throw ApiException.invalid("页码无效");
        return (page-1)*20;
    }
    public void lockActor(long actor){auth.lockActor(actor);}
    public long current(long revision) {
        var rows=c.db.queryForList("SELECT r.id FROM content_revisions k JOIN content_resources r ON r.id=k.resource_id AND r.published_revision_id=k.id WHERE k.id=? AND "+visible("r","k")+" FOR UPDATE",Long.class,revision);
        if(rows.isEmpty())throw ApiException.conflict("知识版本已变化或不可用，请返回原文");
        return rows.get(0);
    }
    @Transactional public Map<String,Object> submit(long actor,Input in) {
        c.require(actor,"knowledge:submit");
        long knowledge=id(in.revisionId()),resource=current(knowledge);
        String type=text(in.type(),20,true),stem=text(in.stem(),500,true),explanation=text(in.explanation(),1500,true);
        if(!Set.of("TRUE_FALSE","SINGLE","MULTIPLE").contains(type)||in.options()==null||in.options().size()<2||in.options().size()>6)
            throw ApiException.invalid("请选择题型并提供 2 至 6 个选项");
        var options=in.options().stream().map(o->text(o,300,true)).toList();
        if(new HashSet<>(options).size()!=options.size()||type.equals("TRUE_FALSE")&&!options.equals(List.of("正确","错误")))
            throw ApiException.invalid("选项重复或判断题格式不正确");
        validate(type,options.size(),in.correct(),true);
        long q=c.insert("INSERT INTO content_resources(resource_type,owner_id) VALUES('QUESTION',?)",actor);
        long v=c.insert("INSERT INTO content_revisions(resource_id,version_no,title,body,created_by,revision_state,submitted_at) VALUES(?,1,'阅读自测',?,?,'IN_REVIEW',UTC_TIMESTAMP(3))",q,stem,actor);
        c.db.update("INSERT INTO question_profiles(revision_id,question_type,explanation) VALUES(?,?,?)",v,type,explanation);
        for(int i=0;i<options.size();i++)
            c.db.update("INSERT INTO question_options(question_revision_id,option_key,option_text,is_correct,position) VALUES(?,?,?,?,?)",v,key(i),options.get(i),in.correct().contains(key(i)),i+1);
        c.db.update("INSERT INTO question_knowledge_links(question_revision_id,knowledge_resource_id,knowledge_revision_id) VALUES(?,?,?)",v,resource,knowledge);
        c.audit(actor,"QUESTION_SUBMIT","REVISION",v);
        return map("id",""+v);
    }
    static void validate(String type,int size,List<String> keys,boolean standard){
        boolean multi="MULTIPLE".equals(type);
        if(keys==null||keys.isEmpty()||keys.size()>size||new HashSet<>(keys).size()!=keys.size()
            ||(!multi&&keys.size()!=1)||(multi&&standard&&keys.size()<2)
            ||keys.stream().anyMatch(k->k==null||k.length()!=1||k.charAt(0)<'A'||k.charAt(0)>='A'+size))
            throw ApiException.invalid("请核对答案，单选和判断选一项，多选题的标准答案至少两项");
    }
    record Prompt(String stem,String type,List<String> options){}
    record Solution(List<String> correct,String explanation){}
    public Prompt prompt(Map<String,Object> row){
        return new Prompt(sid(row.get("body")),sid(row.get("question_type")),c.db.queryForList("SELECT option_text FROM question_options WHERE question_revision_id=? ORDER BY position",String.class,row.get("id")));
    }
    public Solution solution(Map<String,Object> row){
        return new Solution(c.db.queryForList("SELECT option_key FROM question_options WHERE question_revision_id=? AND is_correct=1 ORDER BY position",String.class,row.get("id")),sid(row.get("explanation")));
    }
    // Scope is evaluated on review tasks, separately from question joins and locks.
    // An approved proposal points at the version it published, not its base version.
    private List<Long> eligible(long actor, Long version) {
        String target = "COALESCE(t.revision_id,pr.published_revision_id)";
        String query = "SELECT "+target+"""
             FROM review_tasks t
             LEFT JOIN knowledge_revision_proposals pr ON pr.id=t.proposal_id
             WHERE t.professional_state='CONFIRMED' AND JSON_LENGTH(t.required_domain_ids)>0
               AND (t.revision_id IS NOT NULL OR pr.published_revision_id IS NOT NULL) AND
            """ + auth.taskScopeSql(actor,"t","KNOWLEDGE_REVIEW");
        if(version!=null) return c.db.queryForList(query+" AND "+target+"=? FOR SHARE",Long.class,version);
        return c.db.queryForList(query,Long.class);
    }

    @Transactional(readOnly=true)
    public List<Map<String,Object>> list(long actor,String queue,int page){
        boolean review="review".equals(queue);
        if(!review&&!"mine".equals(queue))throw ApiException.invalid("题库筛选无效");
        c.require(actor,review?"knowledge:review":"knowledge:submit");
        int start=offset(page);
        var args=new ArrayList<Object>();
        args.add(actor);
        String filter;
        if(review){
            var versions=eligible(actor,null);
            if(versions.isEmpty())return List.of();
            filter=LIVE+" WHERE q.owner_id<>? AND v.revision_state='IN_REVIEW' AND "+visible("r","k")
                    +" AND k.id IN ("+String.join(",",Collections.nCopies(versions.size(),"?"))+")";
            args.addAll(versions);
        }else filter=" JOIN content_revisions k ON k.id=l.knowledge_revision_id WHERE q.owner_id=?";
        args.add(start);
        var rows=c.db.queryForList("SELECT v.id,v.body,v.revision_state,p.question_type,p.explanation,p.review_note,k.title,k.resource_id,k.id AS kid "+BANK+filter+" ORDER BY v.id DESC LIMIT 20 OFFSET ?",args.toArray());
        return rows.stream().map(row->map("id",sid(row.get("id")),"title",row.get("title"),"resourceId",sid(row.get("resource_id")),"revisionId",sid(row.get("kid")),"status",row.get("revision_state"),"note",row.get("review_note"),"prompt",prompt(row),"solution",solution(row))).toList();
    }
    @Transactional public void decide(long actor,long revision,Decision decision){
        auth.lockActor(actor);
        c.require(actor,"knowledge:review");
        var row=c.row("SELECT v.resource_id,v.revision_state,k.id AS kid "+BANK+LIVE+" WHERE v.id=? AND q.owner_id<>? FOR UPDATE",revision,actor);
        if(eligible(actor,number(row.get("kid"))).isEmpty())throw ApiException.missing();
        if(!"IN_REVIEW".equals(row.get("revision_state")))throw ApiException.conflict("题目已处理");
        current(number(row.get("kid")));
        c.db.update("UPDATE question_profiles SET reviewer_id=?,review_note=?,reviewed_at=UTC_TIMESTAMP(3) WHERE revision_id=?",actor,text(decision.note(),1000,true),revision);
        c.db.update("UPDATE content_revisions SET revision_state=?,approved_at=IF(?,UTC_TIMESTAMP(3),NULL) WHERE id=?",decision.approve()?"APPROVED":"REJECTED",decision.approve(),revision);
        if(decision.approve())c.db.update("UPDATE content_resources SET visibility_status='PUBLISHED',published_at=UTC_TIMESTAMP(3),published_revision_id=? WHERE id=?",revision,row.get("resource_id"));
        c.audit(actor,decision.approve()?"QUESTION_APPROVE":"QUESTION_REJECT","REVISION",revision);
    }
}
