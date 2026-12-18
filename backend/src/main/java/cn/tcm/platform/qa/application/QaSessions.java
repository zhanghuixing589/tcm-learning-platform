package cn.tcm.platform.qa.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import java.util.*;

/** Private session commands. A session row serializes message creation and archive. */
@Service
public class QaSessions {
    private final ContentSupport data;
    private final TransactionTemplate tx;
    private final cn.tcm.platform.knowledge.application.RagEligibility eligibility;
    public QaSessions(ContentSupport data, PlatformTransactionManager manager,cn.tcm.platform.knowledge.application.RagEligibility eligibility){
        this.eligibility=eligibility;
        this.data=data;this.tx=new TransactionTemplate(manager);
        tx.setIsolationLevel(TransactionTemplate.ISOLATION_READ_COMMITTED);
    }
    void authorize(long actor){
        data.require(actor,"qa:ask");
        if(data.count("SELECT COUNT(*) FROM sys_users WHERE id=? AND status='ACTIVE'",actor)!=1)
            throw ApiException.unauthorized();
    }
    private Map<String,Object> owned(long actor,long session,boolean lock){
        authorize(actor);
        return data.row("SELECT * FROM qa_sessions WHERE id=? AND user_id=? AND archived_at IS NULL"+
            (lock?" FOR UPDATE":""),session,actor);
    }
    public String create(long actor,String title){
        authorize(actor);
        String name=ContentSupport.text(title,160,true);
        return Long.toString(data.insert("INSERT INTO qa_sessions(user_id,title) VALUES(?,?)",actor,name));
    }
    public List<Map<String,Object>> list(long actor){
        authorize(actor);
        return data.db.queryForList("SELECT CAST(id AS CHAR) AS id,title,DATE_FORMAT(created_at,'%Y-%m-%dT%H:%i:%s.%fZ') AS created_at,DATE_FORMAT(updated_at,'%Y-%m-%dT%H:%i:%s.%fZ') AS updated_at FROM qa_sessions WHERE user_id=? AND archived_at IS NULL ORDER BY updated_at DESC,id DESC LIMIT 100",actor);
    }
    public List<Map<String,Object>> history(long actor,long session){
        owned(actor,session,false);
        return data.db.queryForList("SELECT CAST(id AS CHAR) AS id,CAST(parent_message_id AS CHAR) AS parentMessageId,CAST(context_revision_id AS CHAR) AS revisionId,role,body,status,refusal_reason AS refusalReason,DATE_FORMAT(created_at,'%Y-%m-%dT%H:%i:%s.%fZ') AS created_at FROM qa_messages WHERE session_id=? ORDER BY id DESC LIMIT 1000",session);
    }
    public record Submitted(String userMessageId,String assistantMessageId,String status){}
    public Submitted submit(long actor,long session,String requestKey,String body){
        return submit(actor,session,requestKey,body,null);
    }
    public Submitted submit(long actor,long session,String requestKey,String body,Long revision){
        if(requestKey==null||!requestKey.matches("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}"))
            throw ApiException.invalid("消息幂等键必须是小写UUID");
        if(body==null||body.isBlank()||body.indexOf('\0')>=0||body.codePointCount(0,body.length())>4000)
            throw ApiException.invalid("问题须为1至4000字");
        return tx.execute(status->{
            owned(actor,session,true);
            var existing=data.db.queryForList("SELECT id,body,role,context_revision_id FROM qa_messages WHERE session_id=? AND client_request_key=?",session,requestKey);
            if(!existing.isEmpty()){
                var user=existing.get(0);
                if(!Objects.equals(revision,user.get("context_revision_id"))||!"USER".equals(user.get("role"))||!body.equals(user.get("body")))
                    throw ApiException.conflict("幂等键已用于其他消息");
                var reply=data.row("SELECT id,status FROM qa_messages WHERE session_id=? AND parent_message_id=? AND role='ASSISTANT'",session,user.get("id"));
                return new Submitted(user.get("id").toString(),reply.get("id").toString(),reply.get("status").toString());
            }
            if(data.count("SELECT COUNT(*) FROM qa_messages WHERE session_id=? AND status='GENERATING'",session)>0)
                throw ApiException.conflict("当前会话仍有生成中的回答");
            if(revision!=null&&eligibility.eligible(List.of(revision)).isEmpty())throw ApiException.missing();
            long user=data.insert("INSERT INTO qa_messages(session_id,role,body,client_request_key,context_revision_id) VALUES(?,'USER',?,?,?)",session,body,requestKey,revision);
            long reply=data.insert("INSERT INTO qa_messages(session_id,parent_message_id,role,body,status,client_request_key) VALUES(?,?,'ASSISTANT','','GENERATING',?)",session,user,UUID.randomUUID().toString());
            data.insert("""
                INSERT INTO qa_runs(assistant_message_id,route,prompt_version,retrieval_config,status)
                VALUES(?,'HYBRID','q3-v1',JSON_OBJECT('phase','WAITING'),'RUNNING')
                """,reply);
            data.db.update("UPDATE qa_sessions SET updated_at=UTC_TIMESTAMP(3) WHERE id=?",session);
            return new Submitted(Long.toString(user),Long.toString(reply),"GENERATING");
        });
    }
    public void archive(long actor,long session){
        tx.executeWithoutResult(status->{
            owned(actor,session,true);
            if(data.count("SELECT COUNT(*) FROM qa_messages WHERE session_id=? AND status='GENERATING'",session)>0)
                throw ApiException.conflict("请先停止生成");
            data.db.update("UPDATE qa_sessions SET archived_at=UTC_TIMESTAMP(3) WHERE id=?",session);
        });
    }
}
