package cn.tcm.platform.messaging.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.messaging.infrastructure.DirectAccounts;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;

@Service
public class CaseAccess {
    static final String MANAGE="message:case:manage", REVIEW="message:appeal:review",
            MAJOR="message:penalty:review", READ="message:evidence:read", AUDIT="message:audit:read";
    final ContentSupport sql;
    private final DirectAccounts accounts;
    public CaseAccess(ContentSupport sql,DirectAccounts accounts){this.sql=sql;this.accounts=accounts;}

    static ApiException denied(){return new ApiException(403,"FORBIDDEN","当前无权办理，须排除当事人、回避者或原经办人");}

    boolean eligible(long user,Map<String,Object> c){
        String state=sid(c.get("status"));
        if(c.get("closed_at")!=null || sid(user).equals(sid(c.get("subject_id"))) || sid(user).equals(sid(c.get("reporter_id"))))return false;
        String permission=switch(state){
            case "MAJOR" -> MAJOR;
            case "APPEAL","LATE","CORRECTION","REVIEW" -> REVIEW;
            default -> MANAGE;
        };
        if(!sql.has(user,permission))return false;
        if(sql.count("""
            SELECT COUNT(*) FROM dm_case_reviews WHERE case_id=? AND reviewer_id=?
             AND (action IN ('recuse','refer') OR (? AND action IN ('approve','uphold','revoke','adjust','dismiss','decline','decline-major','reject','duplicate')))
            """,c.get("id"),user,!permission.equals(MANAGE))>0)return false;
        return permission.equals(MANAGE) || sql.count("SELECT COUNT(*) FROM dm_decisions WHERE case_id=? AND handler_id=?",c.get("id"),user)==0;
    }

    boolean vacant(Map<String,Object> c){
        if(c.get("assignee_id")==null)return true;
        long current=number(c.get("assignee_id"));
        return sql.count("SELECT COUNT(*) FROM sys_users WHERE id=? AND status='ACTIVE'",current)==0 || !eligible(current,c);
    }

    boolean assigned(long user,Map<String,Object> c){
        return sid(user).equals(sid(c.get("assignee_id"))) && eligible(user,c);
    }

    @Transactional(isolation=Isolation.READ_COMMITTED,noRollbackFor=ApiException.class)
    public Map<String,Object> evidence(long user,long caseId,long evidenceId){
        boolean allowed=false;
        try{
            accounts.active(user,false);
            var c=sql.row("SELECT * FROM dm_governance_cases WHERE id=? FOR UPDATE",caseId);
            if(!assigned(user,c) || !sql.has(user,READ))throw denied();
            var e=sql.row("""
                SELECT *,HEX(digest) checksum FROM dm_evidence_snapshots WHERE id=? AND case_id=?
                """,evidenceId,caseId);
            allowed=true;
            return map("messageId",sid(e.get("source_message_id")),"senderId",sid(e.get("sender_id")),
                    "submitterId",sid(e.get("submitter_id")),"sentAt",utc(e.get("sent_at")),
                    "capturedAt",utc(e.get("captured_at")),"payload",e.get("payload"),"mediaType",e.get("media_type"),
                    "image",e.get("image_bytes"),"digest",e.get("checksum"));
        }finally{
            sql.db.update("INSERT INTO dm_evidence_access(actor_id,case_id,evidence_id,allowed,accessed_at) VALUES(?,?,?,?,UTC_TIMESTAMP(3))",
                    user,caseId,evidenceId,allowed);
        }
    }

    private List<Map<String,Object>> records(String query,Object... args){
        var rows=sql.db.queryForList(query,args);
        for(var row:rows)row.replaceAll((key,value)->value instanceof java.sql.Timestamp ||
                value instanceof java.time.LocalDateTime ? utc(value) : value);
        return rows;
    }

    @Transactional(readOnly=true)
    public Object query(long user,String scope,Long caseId,Map<String,String> filters,int page){
        accounts.active(user,false);
        boolean staff=scope.equals("cases"), owner=scope.equals("message-reports");
        if(page<1 || page>100000)throw ApiException.invalid("页码无效");
        if(staff && !sql.has(user,MANAGE) && !sql.has(user,REVIEW) && !sql.has(user,MAJOR) && !sql.has(user,AUDIT))throw denied();
        var args=new ArrayList<Object>();
        String where=" WHERE 1=1";
        if(!staff){
            where+=owner?" AND reporter_id=?":" AND subject_id=? AND EXISTS(SELECT 1 FROM dm_penalties p WHERE p.case_id=c.id)";
            args.add(user);
        }else{
            where+=" AND reporter_id<>? AND subject_id<>?";
            args.add(user); args.add(user);
            for(var entry:Map.of("status","status","risk","risk_level","subject","subject_id","handler","assignee_id",
                    "number","id","from","created_at >","until","created_at <").entrySet()){
                String value=filters.get(entry.getKey());
                if(value!=null && !value.isBlank()){
                    where+=" AND "+entry.getValue()+"=?";
                    args.add(value);
                }
            }
            if("true".equals(filters.get("due")))where+=" AND due_at<=UTC_TIMESTAMP(3)+INTERVAL 1 DAY";
        }
        if(caseId!=null){where+=" AND id=?";args.add(caseId);}
        var rows=sql.db.queryForList("SELECT *,chain_closed+0 ended FROM dm_governance_cases c"+where+" ORDER BY id DESC LIMIT 20 OFFSET "+(page-1)*20,args.toArray());
        var result=new ArrayList<Map<String,Object>>();
        for(var c:rows){
            long key=number(c.get("id"));
            var item=map("id",sid(key),"status",c.get("status"),"lockVersion",c.get("lock_version"),
                    "createdAt",utc(c.get("created_at")),"dueAt",utc(c.get("due_at")),"rounds",c.get("appeal_rounds"));
            if(staff){
                boolean mine=assigned(user,c);
                item.putAll(map("subject",sid(c.get("subject_id")),"risk",c.get("risk_level"),"handler",sid(c.get("assignee_id")),
                    "canClaim",eligible(user,c) && vacant(c),"mine",mine,"reason",c.get("reason_code")));
                if(caseId!=null){
                    item.put("timeline",records("""
                        SELECT action,next_state state,occurred_at atTime,CAST(actor_id AS CHAR) actor
                        FROM dm_case_events WHERE case_id=? ORDER BY id
                        """,key));
                    if(sql.has(user,AUDIT))item.put("audit",records("""
                        SELECT CAST(actor_id AS CHAR) actor,CAST(evidence_id AS CHAR) evidence,allowed,accessed_at atTime
                        FROM dm_evidence_access WHERE case_id=? ORDER BY id DESC LIMIT 100
                        """,key));
                    if(mine){
                        item.put("history",records("""
                            SELECT severity,ends_at endsAt FROM dm_penalties WHERE user_id=? AND status='ACTIVE'
                            AND (ends_at IS NULL OR ends_at>UTC_TIMESTAMP(3))
                            """,c.get("subject_id")));
                        if(sql.has(user,READ))item.put("evidence",sql.db.queryForList(
                            "SELECT CAST(id AS CHAR) FROM dm_evidence_snapshots WHERE case_id=? ORDER BY id",String.class,key));
                    }
                }
            }else{
                if(owner)item.put("conversationId",sid(c.get("conversation_id")));
                if(owner)item.put("canSupply",c.get("erased_at")==null && Set.of("CLOSED","EVIDENCE").contains(c.get("status")));
                if(owner)item.putAll(map("reason",c.get("reason_code"),"result",c.get("public_result")));
            }
            if(caseId!=null){
                if(!owner && (!staff || assigned(user,c))){
                    item.put("decisions",records("""
                        SELECT CAST(d.id AS CHAR) decisionId,p.severity,d.public_summary summary,d.basis,d.policy_version policy,
                          d.deadline,IF(p.status='ACTIVE' AND p.ends_at<=UTC_TIMESTAMP(3),'EXPIRED',p.status) penaltyStatus,p.starts_at startsAt,p.ends_at endsAt
                        FROM dm_penalties p LEFT JOIN dm_decisions d ON d.id=p.decision_id WHERE p.case_id=? ORDER BY p.id DESC
                        """,key));
                    item.put("decisionId",sid(c.get("current_decision_id")));
                    if(staff && assigned(user,c))item.put("reasons",records("""
                        SELECT outcome,severity,public_summary summary,internal_reason reason,basis,policy_version policy
                        FROM dm_decisions WHERE case_id=? ORDER BY id DESC
                        """,key));
                    if(!staff){
                        item.put("outcomes",records("""
                            SELECT d.outcome,d.public_summary summary,d.policy_version policy,d.basis
                            FROM dm_decisions d WHERE d.case_id=? AND d.notification_id IS NOT NULL
                            ORDER BY d.id DESC
                            """,key));
                        item.put("canAppeal",Set.of("CLOSED","CORRECTION").contains(c.get("status")) && c.get("current_decision_id")!=null && number(c.get("ended"))==0
                            && number(c.get("appeal_rounds"))<2 && sql.count("""
                            SELECT COUNT(*) FROM dm_decisions d WHERE d.id=? AND severity>0
                             AND NOT EXISTS(SELECT 1 FROM dm_appeals a WHERE a.decision_id=d.id)
                            """,c.get("current_decision_id"))>0);
                    }
                }
                return item;
            }
            result.add(item);
        }
        if(caseId!=null)throw ApiException.missing();
        return result;
    }
}
