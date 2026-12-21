package cn.tcm.platform;

import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.identity.application.ProfessionalAuthorizationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import java.nio.file.*;
import java.sql.*;
import java.time.Clock;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

/** Synthetic reviewed mappings only. No connection to application business schema. */
class P6MigrationVerificationTest {
    private String schema;private Connection admin;private JdbcTemplate db;private ContentSupport c;private boolean writes=true;
    private void requireOwnSchema(){assertThat(db.queryForObject("SELECT DATABASE()",String.class)).isEqualTo(schema);assertThat(schema).matches("p6_rehearsal_[a-f0-9]{32}");}
    @AfterEach void dropOnlyThisSyntheticSchema()throws Exception{
        if(admin!=null)try{if(schema!=null&&schema.matches("p6_rehearsal_[a-f0-9]{32}"))admin.createStatement().execute("DROP DATABASE `"+schema+"`");}finally{admin.close();}
    }
    private void requireReviewed(boolean verified){requireOwnSchema();if(!writes||!verified)throw new IllegalStateException("Closed write gate or unverified synthetic mapping");}
    private void roleMap(boolean verified){
        requireReviewed(verified);
        if(c.count("SELECT COUNT(*) FROM sys_user_roles ur JOIN sys_roles r ON r.id=ur.role_id WHERE ur.user_id=900002 AND r.code='CONTENT_OPERATOR'")==0){
            db.update("INSERT INTO sys_user_roles(user_id,role_id,granted_by) SELECT 900002,id,900003 FROM sys_roles WHERE code='CONTENT_OPERATOR'");c.audit(900003,"P6_SYNTHETIC_ROLE_MAP","USER",900002);
        }
    }
    private void dualUseMap(boolean verified){
        requireReviewed(verified);
        if(c.count("SELECT COUNT(*) FROM science_resources WHERE id=800001")==0){
            db.update("INSERT INTO science_resources(id,submitted_by) VALUES(800001,900001)");
            db.update("INSERT INTO science_revisions(id,resource_id,version_no,file_id,title,rights,submitted_by) VALUES(800001,800001,1,800001,'P6 synthetic science',JSON_OBJECT('licenseType','UNKNOWN','publicReadingAllowed',false,'publicDownloadAllowed',false),900001)");
            db.update("UPDATE science_resources SET current_revision_id=800001 WHERE id=800001");c.audit(900003,"P6_SYNTHETIC_SOURCE_MAP","SOURCE",800001);
        }
    }
    private void restoreReviewedRoleMapping(){
        requireOwnSchema();
        if(db.update("DELETE ur FROM sys_user_roles ur JOIN sys_roles r ON r.id=ur.role_id WHERE ur.user_id=900002 AND r.code='CONTENT_OPERATOR'")==1)
            c.audit(900003,"P6_SYNTHETIC_ROLE_RESTORE","USER",900002);
    }
    private List<String> fingerprint(String table,String where){
        var columns=db.queryForList("SELECT COLUMN_NAME FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name=? ORDER BY ORDINAL_POSITION",String.class,table);
        String fields=columns.stream().map(name->"`"+name+"`").collect(java.util.stream.Collectors.joining(","));
        return db.queryForList("SELECT SHA2(CAST(JSON_ARRAY("+fields+") AS CHAR),256) FROM `"+table+"` "+where+" ORDER BY 1",String.class);
    }
    @Test void reviewedSyntheticMigrationIsIdempotentScopedAndReversibleWithoutRewritingHistory()throws Exception{
        Path runtime=Path.of("..","runtime").toRealPath();var state=new ObjectMapper().readTree(runtime.resolve("dev-mysql.json").toFile());
        assertThat(Path.of(state.path("scratch").asText()).toRealPath().startsWith(runtime)).isTrue();
        String base="jdbc:mysql://127.0.0.1:"+state.path("port").asInt()+"/",options="?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&characterEncoding=UTF-8";
        admin=DriverManager.getConnection(base+options,"root","");schema="p6_rehearsal_"+UUID.randomUUID().toString().replace("-","");
        admin.createStatement().execute("CREATE DATABASE `"+schema+"` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
        String url=base+schema+options;Flyway.configure().dataSource(url,"root","").locations("classpath:db/migration").cleanDisabled(true).load().migrate();
        db=new JdbcTemplate(new DriverManagerDataSource(url,"root",""));c=new ContentSupport(db);requireOwnSchema();
        db.update("INSERT INTO sys_users(id,username,password_hash,nickname) VALUES(900001,'p6_synthetic_author','preserved','Synthetic'),(900002,'p6_synthetic_legacy','preserved','Synthetic'),(900003,'p6_synthetic_admin','preserved','Synthetic'),(900004,'p6_synthetic_professional','preserved','Synthetic'),(900005,'p6_synthetic_unverified','preserved','Synthetic')");
        db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT u.id,r.id FROM sys_users u JOIN sys_roles r ON r.code='LEARNER' WHERE u.id BETWEEN 900001 AND 900005");
        for(var entry:Map.of(900001,"CONTRIBUTOR",900002,"REVIEWER",900003,"ADMIN",900004,"PROFESSIONAL_REVIEWER",900005,"REVIEWER").entrySet())db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code=?",entry.getKey(),entry.getValue());
        db.update("INSERT INTO file_objects(id,sha256,storage_key,original_name,mime_type,byte_size,uploaded_by) VALUES(800001,REPEAT('a',64),REPEAT('a',64),'synthetic.txt','text/plain',10,900001)");
        db.update("INSERT INTO file_upload_grants(file_id,user_id,original_name) VALUES(800001,900001,'synthetic.txt')");
        db.update("INSERT INTO source_documents(id,title,source_type,file_id,submitted_by,review_state,rag_use_allowed) VALUES(800001,'Synthetic historical source','BOOK',800001,900001,'APPROVED',0),(800002,'Synthetic pending source','BOOK',800001,900001,'IN_REVIEW',0),(800003,'Synthetic self source','BOOK',800001,900004,'IN_REVIEW',0)");
        db.update("INSERT INTO content_resources(id,resource_type,owner_id) VALUES(800001,'KNOWLEDGE',900001)");
        db.update("INSERT INTO content_revisions(id,resource_id,version_no,title,body,revision_state,created_by) VALUES(800001,800001,1,'Historical version','Synthetic history','APPROVED',900001)");
        db.update("INSERT INTO revision_evidence(id,revision_id,document_id,location_label,quote_text,quote_hash) VALUES(800001,800001,800001,'synthetic page','Synthetic quote',SHA2('Synthetic quote',256))");
        db.update("INSERT INTO review_tasks(id,document_id,submitted_by,reviewer_id,status,review_note,professional_state,reviewed_at) VALUES(800001,800001,900001,900002,'APPROVED','Preserved historical decision','NOT_REQUIRED',UTC_TIMESTAMP(3)),(800002,800002,900001,NULL,'PENDING',NULL,'PENDING',NULL),(800003,800003,900004,NULL,'PENDING',NULL,'PENDING',NULL)");
        db.update("INSERT INTO review_events(id,review_task_id,actor_id,action,note) VALUES(800001,800001,900002,'APPROVE','Preserved history')");
        var protectedRows=new LinkedHashMap<String,List<String>>();
        for(String table:List.of("sys_users","sys_roles","sys_permissions","sys_role_permissions","file_objects","file_upload_grants","source_documents","content_resources","content_revisions","revision_evidence","review_events"))protectedRows.put(table,fingerprint(table,""));
        var historicalTask=fingerprint("review_tasks","WHERE id=800001");
        assertThatThrownBy(()->roleMap(false)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(()->dualUseMap(false)).isInstanceOf(IllegalStateException.class);
        assertThat(c.count("SELECT COUNT(*) FROM science_resources")).isZero();
        roleMap(true);roleMap(true);dualUseMap(true);dualUseMap(true);
        assertThat(c.count("SELECT COUNT(*) FROM science_resources")).isEqualTo(1);
        assertThat(c.count("SELECT COUNT(*) FROM sys_audit_logs WHERE action IN ('P6_SYNTHETIC_ROLE_MAP','P6_SYNTHETIC_SOURCE_MAP')")).isEqualTo(2);
        assertThat(db.queryForMap("SELECT review_state,professional_state,file_id FROM science_revisions WHERE id=800001")).containsEntry("review_state","DRAFT").containsEntry("professional_state","UNDETERMINED").containsEntry("file_id",800001L);
        assertThat(db.queryForObject("SELECT publication_state FROM science_resources WHERE id=800001",String.class)).isEqualTo("DRAFT");
        var professional=new ProfessionalAuthorizationService(c,new ObjectMapper(),Clock.systemUTC());
        assertThat(professional.canTarget(900002,"SOURCE",800002)).isFalse();assertThat(professional.canTarget(900003,"SOURCE",800002)).isFalse();assertThat(professional.canTarget(900005,"SOURCE",800002)).isFalse();
        db.update("INSERT INTO professional_domains(id,code,name,keywords,active) VALUES(800001,'p6-synthetic','Synthetic scope',JSON_ARRAY('Synthetic'),1),(800002,'p6-other','Other scope',JSON_ARRAY('Other'),1)");
        db.update("UPDATE review_tasks SET system_domain_ids=JSON_ARRAY('800001') WHERE id IN (800002,800003)");
        db.update("INSERT INTO professional_authorizations(id,user_id,domain_id,operation,starts_at,expires_at,status,evidence,verified_by,reason) VALUES(800001,900004,800001,'SOURCE_ADMISSION',UTC_TIMESTAMP()-INTERVAL 1 DAY,UTC_TIMESTAMP()+INTERVAL 1 DAY,'ACTIVE','Synthetic verified material',900003,'Synthetic scope only')");
        assertThat(professional.canTarget(900004,"SOURCE",800002)).isTrue();assertThat(professional.canTarget(900004,"SOURCE",800003)).isFalse();
        db.update("UPDATE review_tasks SET system_domain_ids=JSON_ARRAY('800002') WHERE id=800002");assertThat(professional.canTarget(900004,"SOURCE",800002)).isFalse();
        db.update("UPDATE review_tasks SET system_domain_ids=JSON_ARRAY('800001') WHERE id=800002");db.update("UPDATE professional_authorizations SET status='REVOKED' WHERE id=800001");assertThat(professional.canTarget(900004,"SOURCE",800002)).isFalse();
        writes=false;assertThatThrownBy(()->roleMap(true)).isInstanceOf(IllegalStateException.class);assertThatThrownBy(()->dualUseMap(true)).isInstanceOf(IllegalStateException.class);
        restoreReviewedRoleMapping();restoreReviewedRoleMapping();
        assertThat(db.queryForObject("SELECT GROUP_CONCAT(r.code ORDER BY r.code) FROM sys_user_roles ur JOIN sys_roles r ON r.id=ur.role_id WHERE ur.user_id=900002",String.class)).isEqualTo("LEARNER,REVIEWER");
        assertThat(c.count("SELECT COUNT(*) FROM sys_audit_logs WHERE action='P6_SYNTHETIC_ROLE_RESTORE'")).isEqualTo(1);
        assertThat(c.count("SELECT COUNT(*) FROM science_resources")).isEqualTo(1);assertThat(c.count("SELECT COUNT(*) FROM flyway_schema_history WHERE success=1")).isEqualTo(42);
        for(var entry:protectedRows.entrySet())assertThat(fingerprint(entry.getKey(),"")).as(entry.getKey()+" historical content").isEqualTo(entry.getValue());
        assertThat(fingerprint("review_tasks","WHERE id=800001")).isEqualTo(historicalTask);
    }
}
