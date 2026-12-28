package cn.tcm.platform.learning;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;
import static cn.tcm.platform.learning.QuestionBank.*;

@Service
public class ReadingQuiz {
    private final ContentSupport c;
    private final QuestionBank bank;
    private final ObjectMapper json;
    ReadingQuiz(ContentSupport c,QuestionBank bank,ObjectMapper json){this.c=c;this.bank=bank;this.json=json;}
    public record Start(String revisionId,UUID requestKey,String retryOf){}
    public record Answers(Map<String,List<String>> answers){}
    private String encode(Object value){
        try{return json.writeValueAsString(value);}catch(Exception e){throw new IllegalStateException(e);}
    }
    private <T> T decode(Object value,Class<T> type){
        try{return json.readValue(sid(value),type);}catch(Exception e){throw new IllegalStateException(e);}
    }
    private static final String CANDIDATES=BANK+LIVE+" WHERE k.id=? AND "+ACTIVE;
    private static final String RECORDS="""
        FROM quiz_attempts a JOIN learning_assessments m ON m.id=a.assessment_id AND m.assessment_type='READING'
        JOIN quiz_attempt_items first_item ON first_item.attempt_id=a.id AND first_item.position=1
        JOIN question_knowledge_links link ON link.question_revision_id=first_item.question_revision_id
        WHERE a.user_id=?
        """;
    private static final String SUMMARY="SELECT a.*,m.title,m.anchor_resource_id,link.knowledge_revision_id ";
    public Map<String,Object> available(long revision){
        return map("count",Math.min(3,c.count("SELECT COUNT(*) "+CANDIDATES,revision)));
    }
    private Map<String,Object> owned(long actor,long attempt,boolean lock){
        return c.row(SUMMARY+RECORDS+" AND a.id=?"+(lock?" FOR UPDATE":""),actor,attempt);
    }
    private boolean active(Map<String,Object> a){
        return c.count("SELECT COUNT(*) "+CANDIDATES+" AND v.id IN (SELECT question_revision_id FROM quiz_attempt_items WHERE attempt_id=?)",a.get("knowledge_revision_id"),a.get("id"))==number(a.get("total_points"));
    }
    private Map<String,Object> summary(Map<String,Object> a,boolean live){
        return map("id",sid(a.get("id")),"title",a.get("title"),"resourceId",sid(a.get("anchor_resource_id")),
            "revisionId",sid(a.get("knowledge_revision_id")),"submittedAt",utc(a.get("submitted_at")),
            "retryOf",sid(a.get("retry_of")),"score",a.get("earned_points"),"total",a.get("total_points"),"active",live);
    }
    public List<Map<String,Object>> history(long actor,int page){
        return c.db.queryForList(SUMMARY+RECORDS+" AND a.status='SUBMITTED' ORDER BY a.submitted_at DESC,a.id DESC LIMIT 20 OFFSET ?",actor,offset(page))
            .stream().map(a->summary(a,active(a))).toList();
    }
    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED) public Map<String,Object> start(long actor,Start input){
        if(input.requestKey()==null)throw ApiException.invalid("缺少请求标识");
        long revision=id(input.revisionId());
        String key=input.requestKey().toString();
        bank.lockActor(actor);
        var prior=c.db.queryForList(SUMMARY+RECORDS+" AND a.request_key=?",actor,key);
        if(!prior.isEmpty()){
            var old=prior.get(0);
            if(number(old.get("knowledge_revision_id"))!=revision||!Objects.equals(input.retryOf(),sid(old.get("retry_of"))))
                throw ApiException.conflict("请求标识已使用");
            return view(actor,number(old.get("id")));
        }
        long resource=bank.current(revision);
        Long retry=input.retryOf()==null?null:id(input.retryOf());
        String filter="";
        if(retry!=null){
            var old=owned(actor,retry,false);
            if(!"SUBMITTED".equals(old.get("status"))||number(old.get("knowledge_revision_id"))!=revision||!active(old))
                throw ApiException.conflict("原记录不可再练");
            filter=" AND v.id IN (SELECT question_revision_id FROM quiz_attempt_items WHERE attempt_id="+retry+" AND is_correct=0)";
        }
        var rows=c.db.queryForList("SELECT v.id,v.resource_id,v.body,p.question_type,p.explanation,k.title "+CANDIDATES+filter+" ORDER BY RAND() LIMIT 3",revision);
        if(rows.isEmpty())throw ApiException.conflict("暂无可练习的题目");
        // The knowledge row lock serializes template versions for this resource.
        var ids=rows.stream().map(r->number(r.get("id"))).sorted().toList();
        var existing=c.db.queryForList("""
            SELECT m.id FROM learning_assessments m JOIN assessment_questions aq ON aq.assessment_id=m.id
            WHERE m.anchor_resource_id=? AND m.assessment_type='READING' AND m.status='ACTIVE'
            GROUP BY m.id HAVING GROUP_CONCAT(aq.question_revision_id ORDER BY aq.question_revision_id)=? LIMIT 1
            """,Long.class,resource,String.join(",",ids.stream().map(Object::toString).toList()));
        long template;
        if(existing.isEmpty()){
            long version=c.count("SELECT COALESCE(MAX(version_no),0)+1 FROM learning_assessments WHERE anchor_resource_id=? AND assessment_type='READING'",resource);
            template=c.insert("INSERT INTO learning_assessments(anchor_resource_id,assessment_type,version_no,title,status,created_by) VALUES(?,'READING',?,?,'ACTIVE',?)",resource,version,rows.get(0).get("title"),actor);
            int index=0;
            for(var row:rows)c.db.update("INSERT INTO assessment_questions(assessment_id,question_resource_id,question_revision_id,position,points) VALUES(?,?,?,?,1)",template,row.get("resource_id"),row.get("id"),++index);
        }else template=existing.get(0);
        long attempt=c.insert("INSERT INTO quiz_attempts(user_id,assessment_id,request_key,total_points,retry_of) VALUES(?,?,?,?,?)",actor,template,key,rows.size(),retry);
        int position=0;
        for(var row:rows)c.db.update("INSERT INTO quiz_attempt_items(attempt_id,question_resource_id,question_revision_id,position,question_snapshot,answer_key_snapshot,points) VALUES(?,?,?,?,?,?,1)",
            attempt,row.get("resource_id"),row.get("id"),++position,encode(bank.prompt(row)),encode(bank.solution(row)));
        return view(actor,attempt);
    }
    public Map<String,Object> view(long actor,long attempt){
        var a=owned(actor,attempt,false);
        boolean done="SUBMITTED".equals(a.get("status")),live=active(a);
        var result=summary(a,live);
        var items=new ArrayList<Map<String,Object>>();
        result.put("items",items);
        if(!live)return result;
        for(var row:c.db.queryForList("SELECT i.id,i.question_snapshot,i.answer_key_snapshot,b.selected_keys FROM quiz_attempt_items i LEFT JOIN quiz_attempt_answers b ON b.attempt_item_id=i.id WHERE i.attempt_id=? ORDER BY i.position",attempt)){
            var prompt=decode(row.get("question_snapshot"),Prompt.class);
            var item=map("id",sid(row.get("id")),"type",prompt.type(),"stem",prompt.stem(),"options",prompt.options());
            if(done){
                var solution=decode(row.get("answer_key_snapshot"),Solution.class);
                item.put("selected",List.of(decode(row.get("selected_keys"),String[].class)));
                item.put("correct",solution.correct());
                item.put("explanation",solution.explanation());
            }
            items.add(item);
        }
        return result;
    }
    @Transactional public Map<String,Object> submit(long actor,long attempt,Answers input){
        var a=owned(actor,attempt,true);
        if("SUBMITTED".equals(a.get("status")))return view(actor,attempt);
        if(!"IN_PROGRESS".equals(a.get("status"))||!active(a))throw ApiException.conflict("题目已失效，请返回原文");
        var items=c.db.queryForList("SELECT * FROM quiz_attempt_items WHERE attempt_id=? ORDER BY question_resource_id",attempt);
        if(input.answers()==null||input.answers().size()!=items.size())throw ApiException.invalid("请完成所有题目");
        int score=0;
        for(var row:items){
            var keys=input.answers().get(sid(row.get("id")));
            var prompt=decode(row.get("question_snapshot"),Prompt.class);
            validate(prompt.type(),prompt.options().size(),keys,false);
            var expected=decode(row.get("answer_key_snapshot"),Solution.class).correct();
            boolean correct=new HashSet<>(keys).equals(new HashSet<>(expected));
            c.db.update("INSERT INTO quiz_attempt_answers(attempt_item_id,selected_keys) VALUES(?,?)",row.get("id"),encode(keys));
            c.db.update("UPDATE quiz_attempt_items SET earned_points=?,is_correct=? WHERE id=?",correct?1:0,correct,row.get("id"));
            if(correct){
                score++;
                c.db.update("UPDATE user_wrong_questions SET review_state='REVIEWED',last_reviewed_at=UTC_TIMESTAMP(3) WHERE user_id=? AND question_resource_id=?",actor,row.get("question_resource_id"));
            }else c.db.update("""
                INSERT INTO user_wrong_questions(user_id,question_resource_id,last_wrong_item_id,last_wrong_at) VALUES(?,?,?,UTC_TIMESTAMP(3))
                ON DUPLICATE KEY UPDATE wrong_count=wrong_count+1,last_wrong_item_id=?,last_wrong_at=UTC_TIMESTAMP(3),review_state='PENDING'
                """,actor,row.get("question_resource_id"),row.get("id"),row.get("id"));
        }
        c.db.update("UPDATE quiz_attempts SET status='SUBMITTED',submitted_at=UTC_TIMESTAMP(3),earned_points=?,lock_version=lock_version+1 WHERE id=?",score,attempt);
        return view(actor,attempt);
    }
}
