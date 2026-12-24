package cn.tcm.platform.messaging.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.messaging.domain.DirectText;
import cn.tcm.platform.messaging.infrastructure.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.time.*;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;
import static cn.tcm.platform.messaging.application.CaseAccess.denied;

@Service
@Transactional(isolation=Isolation.READ_COMMITTED)
public class MessageCases {
    public record Command(Long lockVersion,String conversationId,List<String> messageIds,String requestId,
            String reasonCode,String statement,boolean blockAlso,String attachmentId,String decisionId,
            String risk,String duplicateId,String reason,String summary,String basis,String policy,
            Integer severity,Integer days,String outcome) {}
    private final ContentSupport sql;
    private final DirectAccounts accounts;
    private final DirectConversations threads;
    private final DirectMessageService direct;
    private final CaseAccess access;
    private final CaseEvidence evidence;
    private final Clock clock;
    public MessageCases(ContentSupport sql,DirectAccounts accounts,DirectConversations threads,DirectMessageService direct,
                        CaseAccess access,CaseEvidence evidence,Clock clock){
        this.sql=sql;this.accounts=accounts;this.threads=threads;this.direct=direct;
        this.access=access;this.evidence=evidence;this.clock=clock;
    }
    private LocalDateTime now(){return LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC).truncatedTo(java.time.temporal.ChronoUnit.MILLIS);}
    private static ApiException conflict(){return ApiException.conflict("案件已变化或当前状态不支持此操作，请刷新");}
    private static void require(boolean ok){if(!ok)throw conflict();}
    private static Map<String,Object> result(Object key,Object status,Object version){
        return map("id",sid(key),"status",status,"lockVersion",version);
    }

    public Map<String,Object> execute(long actor,Long caseId,String action,String key,Command cmd){
        DirectText.checkKey(key);
        if(cmd==null)throw ApiException.invalid("缺少操作参数");
        long thread,subject,reporter;
        if(caseId==null){
            thread=id(cmd.conversationId);
            subject=threads.peerId(actor,thread);
            reporter=actor;
        }else{
            var pair=sql.row("SELECT subject_id,reporter_id,conversation_id FROM dm_governance_cases WHERE id=?",caseId);
            thread=number(pair.get("conversation_id"));subject=number(pair.get("subject_id"));reporter=number(pair.get("reporter_id"));
        }
        // Serialize decisions with delivery. Lock the two members in the same order as chat actions.
        if(actor==subject || actor==reporter)accounts.lock(actor,actor==subject?reporter:subject);
        else{
            accounts.active(actor,true);
            sql.row("SELECT id FROM sys_users WHERE id=? FOR UPDATE",subject);
        }
        byte[] digest=DirectText.hash(action+"|"+caseId+"|"+encode(cmd));
        var prior=sql.db.queryForList("SELECT * FROM dm_case_events WHERE actor_id=? AND request_key=?",actor,key);
        if(!prior.isEmpty()){
            var event=prior.get(0);
            require(Arrays.equals((byte[])event.get("request_hash"),digest));
            return result(event.get("case_id"),event.get("next_state"),event.get("result_version"));
        }
        var at=now();
        String previous=null;
        if(caseId==null){
            if(!"report".equals(action) || !Set.of("ABUSE","SPAM","FRAUD","MEDICAL_AD","ILLEGAL_TRADE","IMPERSONATION",
                    "OBSCENE","PRIVACY","OTHER").contains(text(cmd.reasonCode,32,true)))throw ApiException.invalid("请选择举报原因");
            List<String> selected=cmd.messageIds;
            if(cmd.requestId!=null){
                if(selected!=null && !selected.isEmpty())throw ApiException.invalid("请求与聊天记录请分开选择");
                selected=List.of(sid(sql.row("""
                    SELECT first_message_id FROM dm_requests r JOIN sys_users u ON u.id=r.sender_id
                    WHERE r.id=? AND r.conversation_id=? AND r.recipient_id=? AND (r.pending_slot IS NULL OR u.status='ACTIVE')
                    """,id(cmd.requestId),thread,actor).get("first_message_id")));
            }
            caseId=sql.insert("""
                INSERT INTO dm_governance_cases(reporter_id,subject_id,conversation_id,reason_code,created_at)
                VALUES(?,?,?,?,?)
                """,actor,subject,thread,cmd.reasonCode,at);
            evidence.collect(actor,thread,caseId,selected,cmd.statement,null,true,at);
            if(cmd.blockAlso)direct.block(actor,subject,true);
        }else{
            var c=sql.row("SELECT *,chain_closed+0 ended FROM dm_governance_cases WHERE id=? FOR UPDATE",caseId);
            require(cmd.lockVersion!=null && cmd.lockVersion==number(c.get("lock_version")));
            previous=sid(c.get("status"));
            if("supplements".equals(action)){
                if(actor!=reporter)throw denied();
                boolean requested=previous.equals("EVIDENCE");
                require(requested || previous.equals("CLOSED") && c.get("erased_at")==null);
                if(requested)require(sql.count("SELECT COUNT(*) FROM dm_governance_cases WHERE id=? AND due_at>?",caseId,at)==1);
                evidence.collect(actor,thread,caseId,cmd.messageIds,text(cmd.statement,2000,true),cmd.attachmentId,false,at);
                sql.db.update("""
                    UPDATE dm_governance_cases SET status=?,closed_at=NULL,due_at=NULL WHERE id=?
                    """,requested?"HANDLING":"CORRECTION",caseId);
            }else if(action.equals("appeals") || action.equals("late-intakes")){
                if(actor!=subject)throw denied();
                long decision=id(cmd.decisionId);
                require(Set.of("CLOSED","CORRECTION").contains(previous) && number(c.get("ended"))==0
                    && number(c.get("appeal_rounds"))<2 && sid(decision).equals(sid(c.get("current_decision_id")))
                    && sql.count("SELECT COUNT(*) FROM dm_appeals WHERE decision_id=?",decision)==0);
                boolean late=action.equals("late-intakes");
                require(sql.count("SELECT COUNT(*) FROM dm_decisions WHERE id=? AND severity>0 AND (deadline<=?)=?",decision,at,late)==1);
                evidence.collect(actor,thread,caseId,cmd.messageIds,text(cmd.statement,2000,true),cmd.attachmentId,false,at);
                sql.db.update("INSERT INTO dm_appeals(case_id,decision_id,round_no,status,submitted_at) VALUES(?,?,?,?,?)",
                    caseId,decision,late?null:number(c.get("appeal_rounds"))+1,late?"LATE":"OPEN",at);
                sql.db.update("""
                    UPDATE dm_governance_cases SET status=?,assignee_id=NULL,closed_at=NULL,appeal_rounds=appeal_rounds+? WHERE id=?
                    """,late?"LATE":"APPEAL",late?0:1,caseId);
            }else handle(actor,caseId,c,action,cmd,previous,at);
        }
        sql.db.update("UPDATE dm_governance_cases SET lock_version=lock_version+1 WHERE id=?",caseId);
        var end=sql.row("SELECT status,lock_version FROM dm_governance_cases WHERE id=?",caseId);
        sql.db.update("""
            INSERT INTO dm_case_events(case_id,actor_id,action,previous_state,next_state,request_key,request_hash,result_version,occurred_at)
            VALUES(?,?,?,?,?,?,?,?,?)
            """,caseId,actor,action,previous,end.get("status"),key,digest,end.get("lock_version"),at);
        if(!Set.of("claim","recuse","refer","limit").contains(action))
            notice(sql,reporter,caseId,"举报进度已更新，请查看我的举报。",at);
        return result(caseId,end.get("status"),end.get("lock_version"));
    }

    private static final com.fasterxml.jackson.databind.ObjectMapper JSON=new com.fasterxml.jackson.databind.ObjectMapper();
    private static String encode(Command cmd){
        try{return JSON.writeValueAsString(cmd);}
        catch(com.fasterxml.jackson.core.JsonProcessingException ex){throw ApiException.invalid("案件参数无效");}
    }

    static long notice(ContentSupport sql,long user,long caseId,String body,LocalDateTime at){
        return sql.insert("""
            INSERT INTO user_notifications(user_id,event_key,kind,title,body,relative_path,priority,created_at)
            VALUES(?,?,'DM_GOVERNANCE','私信治理',?,'/messages/cases','IMPORTANT',?)
            """,user,"dm:"+caseId+":"+UUID.randomUUID(),body,at);
    }

    private void handle(long actor,long key,Map<String,Object> c,String action,Command cmd,String state,LocalDateTime at){
        if(action.equals("claim")){
            if(!access.eligible(actor,c) || !access.vacant(c))throw denied();
            sql.db.update("UPDATE dm_governance_cases SET assignee_id=? WHERE id=?",actor,key);
            return;
        }
        if(!access.assigned(actor,c))throw denied();
        long subject=number(c.get("subject_id"));
        String reason=text(cmd.reason,1000,true);
        sql.db.update("INSERT INTO dm_case_reviews(case_id,reviewer_id,action,reason,reviewed_at) VALUES(?,?,?,?,?)",
                key,actor,action,reason,at);
        switch(action){
            case "recuse" -> sql.db.update("UPDATE dm_governance_cases SET assignee_id=NULL WHERE id=?",key);
            case "accept" -> {
                require(state.equals("NEW"));
                if(!Set.of("HIGH","NORMAL","LOW").contains(text(cmd.risk,10,true)))throw ApiException.invalid("风险等级无效");
                sql.db.update("UPDATE dm_governance_cases SET status='HANDLING',risk_level=? WHERE id=?",cmd.risk,key);
            }
            case "reject","duplicate" -> {
                require(state.equals("NEW"));
                Long linked=null;
                if(action.equals("duplicate")){
                    linked=id(cmd.duplicateId);
                    require(linked<key && sql.count("SELECT COUNT(*) FROM dm_governance_cases WHERE id=? AND subject_id=? AND reporter_id<>?",linked,subject,actor)==1);
                }
                sql.db.update("UPDATE dm_governance_cases SET duplicate_id=? WHERE id=?",linked,key);
                close(key,text(cmd.summary,500,true),at);
            }
            case "request-evidence" -> {
                require(state.equals("HANDLING"));
                sql.db.update("UPDATE dm_governance_cases SET status='EVIDENCE',due_at=?,public_result=? WHERE id=?",
                        at.plusDays(7),text(cmd.summary,500,true),key);
            }
            case "refer" -> {
                require(state.equals("HANDLING"));
                sql.db.update("UPDATE dm_governance_cases SET status='REVIEW',assignee_id=NULL WHERE id=?",key);
            }
            case "limit" -> {
                require(state.equals("HANDLING"));
                require(sql.count("SELECT COUNT(*) FROM dm_penalties WHERE case_id=? AND decision_id IS NULL AND ends_at>?",key,at)==0);
                penalty(key,null,subject,2,1,at);
                notice(sql,subject,key,"已临时限制主动联系陌生人 24 小时。",at);
            }
            case "admit","decline" -> {
                require(state.equals("LATE"));
                if(action.equals("admit")){
                    sql.db.update("UPDATE dm_appeals SET round_no=?,status='OPEN' WHERE case_id=? AND status='LATE'",number(c.get("appeal_rounds"))+1,key);
                    sql.db.update("UPDATE dm_governance_cases SET status='APPEAL',appeal_rounds=appeal_rounds+1 WHERE id=?",key);
                }else{
                    sql.db.update("UPDATE dm_appeals SET status='DECLINED' WHERE case_id=? AND status='LATE'",key);
                    close(key,sid(c.get("public_result")),at);
                }
                notice(sql,subject,key,action.equals("admit")?"逾期申诉已受理。":"逾期申请未获受理。",at);
            }
            case "uphold","dismiss" -> {
                require(state.equals(action.equals("uphold")?"APPEAL":"CORRECTION"));
                if(state.equals("APPEAL")){
                    sql.db.update("UPDATE dm_governance_cases SET chain_closed=1 WHERE id=?",key);
                    sql.db.update("UPDATE dm_appeals SET status='UPHELD' WHERE case_id=? AND status='OPEN'",key);
                    notice(sql,subject,key,"申诉复核维持原决定。",at);
                }
                close(key,sid(c.get("public_result")),at);
            }
            case "approve","decline-major" -> {
                require(state.equals("MAJOR"));
                long proposal=number(c.get("proposed_id"));
                if(action.equals("approve"))activate(key,subject,proposal,at);
                else sql.db.update("""
                    UPDATE dm_governance_cases SET status=(SELECT previous_state FROM dm_case_events
                      WHERE case_id=? AND action IN ('decide','adjust') ORDER BY id DESC LIMIT 1),
                      proposed_id=NULL,assignee_id=NULL WHERE id=?
                    """,key,key);
            }
            case "decide","adjust","revoke" -> {
                require(action.equals("decide")?Set.of("HANDLING","REVIEW").contains(state):
                    Set.of("APPEAL","CORRECTION").contains(state));
                String outcome=action.equals("revoke")?"REVOKED":text(cmd.outcome,24,true);
                if(!action.equals("revoke") && !Set.of("CLEAR","INSUFFICIENT","VIOLATION").contains(outcome))
                    throw ApiException.invalid("结论无效");
                int severity=outcome.equals("VIOLATION")?Objects.requireNonNullElse(cmd.severity,0):0;
                if(outcome.equals("VIOLATION") && (severity<1 || severity>6 || severity==2 && (cmd.days==null || cmd.days<1 || cmd.days>365000)))
                    throw ApiException.invalid("请核对处罚等级及期限");
                long decision=sql.insert("""
                    INSERT INTO dm_decisions(case_id,handler_id,outcome,public_summary,internal_reason,basis,policy_version,
                       prior_id,severity,days_count,decided_at) VALUES(?,?,?,?,?,?,?,?,?,?,?)
                    """,key,actor,outcome,text(cmd.summary,500,true),reason,text(cmd.basis,300,true),text(cmd.policy,64,true),
                        c.get("current_decision_id"),severity,severity==2?cmd.days:null,at);
                if(severity==6)sql.db.update("UPDATE dm_governance_cases SET status='MAJOR',assignee_id=NULL,proposed_id=? WHERE id=?",decision,key);
                else activate(key,subject,decision,at);
            }
            default -> throw ApiException.invalid("不支持的案件操作");
        }
    }

    private void penalty(long key,Long decision,long subject,int severity,int days,LocalDateTime at){
        LocalDateTime end=switch(severity){
            case 2 -> at.plusDays(days);
            case 3 -> at.plusDays(1);
            case 4 -> at.plusDays(7);
            case 5 -> at.plusDays(30);
            default -> null;
        };
        sql.db.update("INSERT INTO dm_penalties(case_id,decision_id,user_id,severity,starts_at,ends_at) VALUES(?,?,?,?,?,?)",
                key,decision,subject,severity,at,end);
    }

    private void activate(long key,long subject,long decision,LocalDateTime at){
        var d=sql.row("SELECT * FROM dm_decisions WHERE id=? AND case_id=?",decision,key);
        int severity=(int)number(d.get("severity"));
        sql.db.update("UPDATE dm_penalties SET status='REVOKED',revoked_at=? WHERE case_id=? AND status='ACTIVE'",at,key);
        if(severity>0 || sql.count("SELECT COUNT(*) FROM dm_penalties WHERE case_id=?",key)>0){
            long notice=notice(sql,subject,key,"私信处理决定已更新，请查看我的处罚。",at);
            var deadline=at.plusHours(8).toLocalDate().plusDays(7).atStartOfDay().minusHours(8);
            sql.db.update("UPDATE dm_decisions SET notification_id=?,deadline=? WHERE id=?",notice,severity>0?deadline:null,decision);
        }
        if(severity>0)penalty(key,decision,subject,severity,severity==2?(int)number(d.get("days_count")):0,at);
        sql.db.update("UPDATE dm_appeals SET status=? WHERE case_id=? AND status='OPEN'",severity==0?"REVOKED":"ADJUSTED",key);
        sql.db.update("""
            UPDATE dm_governance_cases SET current_decision_id=?,proposed_id=NULL,
             chain_closed=(chain_closed OR appeal_rounds>=2 OR (appeal_rounds>0 AND ?=0)) WHERE id=?
            """,decision,severity,key);
        close(key,sid(d.get("public_summary")),at);
    }

    private void close(long key,String summary,LocalDateTime at){
        sql.db.update("""
            UPDATE dm_governance_cases SET status='CLOSED',assignee_id=NULL,due_at=NULL,closed_at=?,public_result=? WHERE id=?
            """,at,summary,key);
    }
}
