package cn.tcm.platform;

import org.springframework.jdbc.core.JdbcTemplate;
import java.util.*;

/** Explicit, concrete scopes for old workflow regressions. Pre-review itself is tested through real APIs separately. */
public final class ProfessionalReviewFixtures {
    public static void task(JdbcTemplate db,long actor,Object taskId) {
        if(db.queryForObject("SELECT COUNT(*) FROM sys_user_roles ur JOIN sys_roles r ON r.id=ur.role_id WHERE ur.user_id=? AND r.code='PROFESSIONAL_REVIEWER'",Long.class,actor)==0)return;
        var t=db.queryForMap("SELECT * FROM review_tasks WHERE id=?",taskId);
        if(t.get("document_id")==null&&t.get("proposal_id")==null&&db.queryForObject("SELECT resource_type FROM content_resources r JOIN content_revisions v ON v.resource_id=r.id WHERE v.id=?",String.class,t.get("revision_id")).equals("ARTICLE"))return;
        String op=t.get("document_id")!=null?"SOURCE_ADMISSION":"KNOWLEDGE_REVIEW";
        String code="fixture-"+taskId;
        db.update("INSERT INTO professional_domains(code,name,keywords) VALUES(?,?,JSON_ARRAY()) ON DUPLICATE KEY UPDATE id=id",code,"Workflow fixture "+taskId);
        long domain=db.queryForObject("SELECT id FROM professional_domains WHERE code=?",Long.class,code);
        String verifier="scope_verifier_"+taskId;
        db.update("INSERT INTO sys_users(username,password_hash,nickname) VALUES(?,'unused','Scope verifier fixture') ON DUPLICATE KEY UPDATE id=id",verifier);
        long admin=db.queryForObject("SELECT id FROM sys_users WHERE username=?",Long.class,verifier);
        db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code IN ('LEARNER','ADMIN') ON DUPLICATE KEY UPDATE user_id=user_id",admin);
        db.update("INSERT INTO professional_authorizations(user_id,domain_id,operation,starts_at,expires_at,status,evidence,verified_by) VALUES(?,?,?,UTC_TIMESTAMP(3)-INTERVAL 1 DAY,UTC_TIMESTAMP(3)+INTERVAL 1 DAY,'ACTIVE','Workflow fixture explicit scope',?) ON DUPLICATE KEY UPDATE id=id",actor,domain,op,admin);
        if(!"CONFIRMED".equals(t.get("professional_state")))db.update("UPDATE review_tasks SET professional_state='CONFIRMED',system_domain_ids=JSON_ARRAY(),supplement_domain_ids=JSON_ARRAY(),required_domain_ids=JSON_ARRAY(?),professional_confirmed_by=?,professional_note='Preconfirmed workflow fixture' WHERE id=?",Long.toString(domain),actor,taskId);
        else { // Concurrent reviewers must cover the same concrete task scope.
            var current=db.queryForObject("SELECT required_domain_ids FROM review_tasks WHERE id=?",String.class,taskId);
            if(!current.contains("\""+domain+"\""))throw new IllegalStateException("Unexpected fixture scope");
        }
    }
    static void target(JdbcTemplate db,long actor,String field,Object id) {
        if(!Set.of("document_id","revision_id","proposal_id").contains(field))throw new IllegalArgumentException();
        for(var row:db.queryForList("SELECT id FROM review_tasks WHERE "+field+"=?",id))task(db,actor,row.get("id"));
    }
    static void cleanupUser(JdbcTemplate db,long actor){
        var scopes=db.queryForList("SELECT DISTINCT d.id,d.code,d.name FROM professional_domains d JOIN professional_authorizations g ON g.domain_id=d.id WHERE g.user_id=?",actor);
        db.update("DELETE FROM professional_authorizations WHERE user_id=?",actor);
        for(var d:scopes){
            String code=d.get("code").toString();if(!code.matches("fixture-[0-9]+")||!("Workflow fixture "+code.substring(8)).equals(d.get("name")))continue;
            long domain=((Number)d.get("id")).longValue();
            if(db.queryForObject("SELECT COUNT(*) FROM professional_authorizations WHERE domain_id=?",Long.class,domain)>0)continue;
            if(db.queryForObject("SELECT COUNT(*) FROM review_tasks WHERE JSON_CONTAINS(COALESCE(required_domain_ids,JSON_ARRAY()),JSON_QUOTE(?)) OR JSON_CONTAINS(COALESCE(system_domain_ids,JSON_ARRAY()),JSON_QUOTE(?)) OR JSON_CONTAINS(COALESCE(supplement_domain_ids,JSON_ARRAY()),JSON_QUOTE(?))",Long.class,""+domain,""+domain,""+domain)>0)continue;
            db.update("DELETE FROM professional_domains WHERE id=?",domain);
            String verifier="scope_verifier_"+code.substring(8);
            db.update("DELETE ur FROM sys_user_roles ur JOIN sys_users u ON u.id=ur.user_id WHERE u.username=? AND u.password_hash='unused' AND u.nickname='Scope verifier fixture'",verifier);
            db.update("DELETE FROM sys_users WHERE username=? AND password_hash='unused' AND nickname='Scope verifier fixture'",verifier);
        }
    }
}
