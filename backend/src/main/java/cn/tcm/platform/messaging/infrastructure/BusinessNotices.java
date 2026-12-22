package cn.tcm.platform.messaging.infrastructure;

import cn.tcm.platform.community.infrastructure.CommunityWorkflowRepository;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.identity.application.ProfessionalAuthorizationService;
import java.util.Map;
import org.springframework.stereotype.Component;
import static cn.tcm.platform.content.ContentSupport.*;

/** A delivery records the original recipient, never a continuing grant to internal material. */
@Component
public class BusinessNotices {
    private final ContentSupport sql;
    private final ProfessionalAuthorizationService professional;
    private final CommunityWorkflowRepository governance;

    public BusinessNotices(ContentSupport sql, ProfessionalAuthorizationService professional,
                           CommunityWorkflowRepository governance) {
        this.sql=sql;
        this.professional=professional;
        this.governance=governance;
    }

    public void present(long owner, Map<String,Object> row, Map<String,Object> view) {
        String kind=row.get("kind").toString();
        if(row.get("withdrawn_at")!=null) {
            redact(view,"公告已撤回","该版本已撤回，无需确认。","WITHDRAWN");
            return;
        }
        if("TASKS".equals(row.get("sub"))) {
            String path=taskPath(owner,kind,row.get("event_key").toString());
            if(path==null) {
                redact(view,"工作提醒","任务已结束或当前无权查看。","UNAVAILABLE");
                return;
            }
            view.put("relativePath",path);
        }
        if("COMMUNITY_DECISION".equals(kind)){
            var decisions=sql.db.queryForList("""
                SELECT appeal_deadline FROM community_governance_decisions
                WHERE author_notification_id=? AND appeal_deadline IS NOT NULL
                """,row.get("id"));
            if(!decisions.isEmpty())view.put("appealDeadline",utc(decisions.get(0).get("appeal_deadline")));
        }
        view.put("announcementVersionId",sid(row.get("announcement_version_id")));
        view.put("correctionOfVersionId",sid(row.get("correction_of_version_id")));
        view.put("acknowledgedAt",utc(row.get("confirmed_at")));
        if("SCIENCE_REVIEW_RESULT".equals(kind) || "SCIENCE_REVIEW_REQUESTED".equals(kind))
            view.put("relativePath","/science/cases");
    }

    private static void redact(Map<String,Object> view,String title,String body,String state) {
        view.put("title",title);
        view.put("body",body);
        view.put("relativePath",null);
        view.put("resourceId",null);
        view.put("requiresAck",false);
        view.put("targetState",state);
    }

    private String taskPath(long owner,String kind,String key) {
        long id;
        try { id=Long.parseLong(key.substring(key.lastIndexOf(':')+1)); }
        catch(NumberFormatException invalid) { return null; }
        if("SCIENCE_REVIEW_ASSIGNED".equals(kind)) {
            var tasks=sql.db.queryForList("""
                SELECT * FROM review_tasks WHERE id=? AND reviewer_id=? AND submitted_by<>?
                  AND science_review_type='DISPUTE' AND status='PENDING'
                """,id,owner,owner);
            return !tasks.isEmpty() && professional.canTask(owner,tasks.get(0)) ? "/reviews/"+id : null;
        }
        if("SCIENCE_DISPUTE".equals(kind)) {
            return sql.has(owner,"system:role:manage") && sql.count("""
                SELECT COUNT(*) FROM sys_user_roles ur JOIN sys_roles r ON ur.role_id=r.id
                JOIN science_cases sc ON sc.id=? AND sc.case_type='DISPUTE' AND sc.status='OPEN'
                WHERE ur.user_id=? AND r.code='ADMIN'
                """,id,owner)>0 ? "/science/cases" : null;
        }
        if(!"COMMUNITY_REVIEW_REMINDER".equals(kind))return null;
        String[] parts=key.split(":");
        if(parts.length!=4)return null;
        String table=switch(parts[2]){
            case "community_appeals","community_appeal_intake_requests","community_correction_requests" -> parts[2];
            default -> null;
        };
        if(table==null || !sql.has(owner,table.equals("community_correction_requests")
                ?"community:case:manage":"community:appeal:review"))return null;
        var cases=sql.db.queryForList("SELECT q.case_id,COALESCE(c.user_id,r.owner_id) author FROM "+table+" "+"""
             q JOIN community_governance_cases g ON g.id=q.case_id
             LEFT JOIN community_comments c ON c.id=g.comment_id
             LEFT JOIN content_resources r ON r.id=g.resource_id
             WHERE q.id=? AND q.status IN ('PENDING','DEFERRED')
            """,id);
        if(cases.isEmpty())return null;
        long caseId=number(cases.get(0).get("case_id"));
        return governance.conflicted(owner,caseId,number(cases.get(0).get("author")),true)
                ?null:"/community/governance/cases/"+caseId;
    }
}
