package cn.tcm.platform;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

/** Real MySQL upgrade checks. Every test owns a fresh schema on the worktree's isolated instance. */
class RolePermissionMigrationTest {
    @Test void finalCutoverRetiresLegacyTemplatesWithoutRewritingUsersOrHistory() throws Exception {
        migrate("25");
        sql("INSERT INTO sys_users(id,username,password_hash,nickname) VALUES(930001,'p6_retained','unchanged','Synthetic')");
        sql("INSERT INTO sys_user_roles(user_id,role_id) SELECT 930001,id FROM sys_roles WHERE code IN ('LEARNER','REVIEWER')");
        migrate(null);migrate(null);
        assertThat(number("SELECT COUNT(*) FROM sys_role_permissions rp JOIN sys_roles r ON r.id=rp.role_id WHERE r.code='REVIEWER'")).isZero();
        assertThat(number("SELECT COUNT(*) FROM sys_role_permissions rp JOIN sys_permissions p ON p.id=rp.permission_id WHERE p.code IN ('contribution:submit','community:moderate')")).isZero();
        assertThat(number("SELECT COUNT(*) FROM sys_role_permissions rp JOIN sys_roles r ON r.id=rp.role_id JOIN sys_permissions p ON p.id=rp.permission_id WHERE p.code='community:article:history' AND r.code='CONTENT_OPERATOR'")).isEqualTo(1);
        assertThat(number("SELECT COUNT(*) FROM sys_user_roles WHERE user_id=930001")).isEqualTo(2);
        assertThat(string("SELECT password_hash FROM sys_users WHERE id=930001")).isEqualTo("unchanged");
        assertThat(number("SELECT COUNT(*) FROM professional_authorizations")).isZero();
        assertThat(number("SELECT COUNT(*) FROM science_resources")).isZero();
    }
    private String schema;
    private String serverUrl;
    private String url;
    private Connection admin;
    private Connection db;

    @BeforeEach void isolatedSchema() throws Exception {
        Path runtime=Path.of("..", "runtime").toAbsolutePath().normalize().toRealPath();
        JsonNode state=new ObjectMapper().readTree(runtime.resolve("dev-mysql.json").toFile());
        Path scratch=Path.of(state.path("scratch").asText()).toAbsolutePath().normalize().toRealPath();
        assertThat(scratch.startsWith(runtime)).as("MySQL data directory must belong to this worktree").isTrue();
        int port=state.path("port").asInt();
        assertThat(port).isBetween(1024,65535);
        serverUrl="jdbc:mysql://127.0.0.1:"+port+"/";
        String options="?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&characterEncoding=UTF-8";
        admin=DriverManager.getConnection(serverUrl+options,"root","");
        schema="roles_migration_"+UUID.randomUUID().toString().replace("-", "");
        admin.createStatement().execute("CREATE DATABASE `"+schema+"` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
        url=serverUrl+schema+options;
        db=DriverManager.getConnection(url,"root","");
    }
    @AfterEach void dropOnlyOwnedSchema() throws Exception {
        if(db!=null) db.close();
        if(admin!=null) {
            try {
                if(schema!=null && schema.matches("roles_migration_[a-f0-9]{32}"))
                    admin.createStatement().execute("DROP DATABASE `"+schema+"`");
            } finally { admin.close(); }
        }
    }
    private void migrate(String target) {
        var config=Flyway.configure().dataSource(url,"root","").locations("classpath:db/migration").cleanDisabled(true);
        if(target!=null) config.target(target);
        config.load().migrate();
    }
    private void sql(String query) throws SQLException { try(var st=db.createStatement()){st.execute(query);} }
    private long number(String query) throws SQLException {try(var st=db.createStatement();var rs=st.executeQuery(query)){rs.next();return rs.getLong(1);}}
    private String string(String query) throws SQLException {try(var st=db.createStatement();var rs=st.executeQuery(query)){rs.next();return rs.getString(1);}}

    @Test void upgradesV17WithoutGrantingRolesOrRewritingReviewsAndIsRepeatable() throws Exception {
        migrate("17");
        sql("INSERT INTO sys_users(id,username,password_hash,nickname) VALUES(900001,'roles_legacy','unused','迁移夹具')");
        sql("INSERT INTO sys_user_roles(user_id,role_id) SELECT 900001,id FROM sys_roles WHERE code IN ('LEARNER','REVIEWER')");
        sql("INSERT INTO source_documents(id,title,source_type,source_url,submitted_by) VALUES(900001,'迁移来源','WEB','https://example.com',900001)");
        sql("INSERT INTO review_tasks(id,document_id,submitted_by) VALUES(900001,900001,900001)");
        long permissions=number("SELECT COUNT(*) FROM sys_role_permissions rp JOIN sys_roles r ON r.id=rp.role_id WHERE r.code='REVIEWER'");
        migrate("18");
        assertThat(number("SELECT COUNT(*) FROM sys_roles")).isEqualTo(7);
        assertThat(number("SELECT COUNT(*) FROM sys_user_roles WHERE user_id=900001")).isEqualTo(2);
        assertThat(number("SELECT COUNT(*) FROM sys_role_permissions rp JOIN sys_roles r ON r.id=rp.role_id WHERE r.code='REVIEWER'")).isEqualTo(permissions);
        assertThat(number("SELECT document_id FROM review_tasks WHERE id=900001")).isEqualTo(900001);
        assertThat(string("SELECT title FROM source_documents WHERE id=900001")).isEqualTo("迁移来源");
        assertDormantTemplates();
        long mappings=number("SELECT COUNT(*) FROM sys_role_permissions");
        migrate("18");
        assertThat(number("SELECT COUNT(*) FROM sys_role_permissions")).isEqualTo(mappings);
    }
    @Test void freshSchemaHasTargetDictionaryWithoutOpeningUnimplementedProfessionalActions() throws Exception {
        migrate("18");
        assertThat(number("SELECT COUNT(*) FROM sys_roles")).isEqualTo(7);
        assertDormantTemplates();
    }
    private void assertDormantTemplates() throws Exception {
        assertThat(number("SELECT COUNT(*) FROM sys_permissions WHERE code IN ('source:submit','knowledge:submit','science:submit','source:review','science:review','science:publish','science:catalog:manage','science:professional:review','community:case:manage','community:appeal:review','community:section:govern')")).isEqualTo(11);
        assertThat(number("SELECT COUNT(*) FROM sys_role_permissions rp JOIN sys_roles r ON r.id=rp.role_id JOIN sys_permissions p ON p.id=rp.permission_id WHERE r.code IN ('PROFESSIONAL_REVIEWER','CONTENT_OPERATOR','COMMUNITY_MODERATOR') AND p.code IN ('knowledge:review','community:moderate','system:role:manage')")).isZero();
        assertThat(number("SELECT COUNT(*) FROM sys_role_permissions rp JOIN sys_roles r ON r.id=rp.role_id JOIN sys_permissions p ON p.id=rp.permission_id WHERE r.code='CONTENT_OPERATOR' AND p.code='science:review'")).isEqualTo(1);
    }
    @Test void upgradesV18KeepHistoricalDecisionsAndRequirePreReviewForPendingSources()throws Exception{
        migrate("18");
        sql("INSERT INTO sys_users(id,username,password_hash,nickname) VALUES(910001,'p2_migration_owner','unused','Owner'),(910002,'p2_historical_reviewer','unused','Historical reviewer')");
        sql("INSERT INTO sys_user_roles(user_id,role_id) SELECT 910001,id FROM sys_roles WHERE code='LEARNER'");
        sql("INSERT INTO source_documents(id,title,source_type,source_url,submitted_by,review_state) VALUES(910001,'Pending source','WEB','https://example.test',910001,'IN_REVIEW'),(910002,'Historical source','WEB','https://example.test',910001,'APPROVED')");
        sql("INSERT INTO review_tasks(id,document_id,submitted_by,status,review_note,reviewer_id,reviewed_at) VALUES(910001,910001,910001,'PENDING',NULL,NULL,NULL),(910002,910002,910001,'APPROVED','Historical approval',910002,UTC_TIMESTAMP(3))");
        migrate(null);migrate(null);
        assertThat(string("SELECT professional_state FROM review_tasks WHERE id=910001")).isEqualTo("PENDING");
        assertThat(string("SELECT professional_state FROM review_tasks WHERE id=910002")).isEqualTo("NOT_REQUIRED");
        assertThat(string("SELECT review_note FROM review_tasks WHERE id=910002")).isEqualTo("Historical approval");
        assertThat(number("SELECT COUNT(*) FROM review_tasks WHERE authorization_snapshot IS NOT NULL")).isZero();
        assertThat(number("SELECT COUNT(*) FROM professional_authorizations")).isZero();
        assertThat(number("SELECT COUNT(*) FROM professional_domains")).isEqualTo(12);
        assertThat(number("SELECT COUNT(*) FROM sys_user_roles WHERE user_id=910001")).isEqualTo(1);
        assertThat(number("SELECT COUNT(*) FROM async_jobs")).isZero();
        assertThat(number("SELECT COUNT(*) FROM sys_role_permissions rp JOIN sys_roles r ON r.id=rp.role_id JOIN sys_permissions p ON p.id=rp.permission_id WHERE r.code='PROFESSIONAL_REVIEWER' AND p.code='knowledge:review'")).isEqualTo(1);
    }
    @Test void upgradesV24SplitPinWithoutMigratingAccountsOwnersOrLegacyReviews()throws Exception{
        migrate("24");
        sql("INSERT INTO sys_users(id,username,password_hash,nickname) VALUES(920001,'p5_migration_owner','unused','Synthetic owner')");
        sql("INSERT INTO sys_user_roles(user_id,role_id) SELECT 920001,id FROM sys_roles WHERE code IN ('LEARNER','REVIEWER')");
        sql("UPDATE community_sections SET owner_id=920001 WHERE code='purpose-discussion'");
        String roles=string("SELECT GROUP_CONCAT(role_id ORDER BY role_id) FROM sys_user_roles WHERE user_id=920001");
        String owners=string("SELECT GROUP_CONCAT(CONCAT(id,':',COALESCE(owner_id,0)) ORDER BY id) FROM community_sections");
        long mappings=number("SELECT COUNT(*) FROM sys_role_permissions");
        migrate("25");migrate("25");
        assertThat(string("SELECT GROUP_CONCAT(role_id ORDER BY role_id) FROM sys_user_roles WHERE user_id=920001")).isEqualTo(roles);
        assertThat(string("SELECT GROUP_CONCAT(CONCAT(id,':',COALESCE(owner_id,0)) ORDER BY id) FROM community_sections")).isEqualTo(owners);
        assertThat(number("SELECT COUNT(*) FROM sys_roles")).isEqualTo(7);
        assertThat(number("SELECT COUNT(*) FROM sys_role_permissions")).isEqualTo(mappings+2);
        assertThat(number("SELECT COUNT(*) FROM sys_role_permissions rp JOIN sys_roles r ON r.id=rp.role_id JOIN sys_permissions p ON p.id=rp.permission_id WHERE p.code='community:post:pin' AND r.code IN ('COMMUNITY_MODERATOR','REVIEWER')")).isEqualTo(2);
        assertThat(number("SELECT COUNT(*) FROM sys_role_permissions rp JOIN sys_roles r ON r.id=rp.role_id JOIN sys_permissions p ON p.id=rp.permission_id WHERE r.code='COMMUNITY_MODERATOR' AND p.code IN ('community:moderate','community:section:manage','community:topic:manage','community:quota:manage','system:user:manage','source:review','knowledge:review')")).isZero();
        assertThat(number("SELECT COUNT(*) FROM sys_role_permissions rp JOIN sys_roles r ON r.id=rp.role_id JOIN sys_permissions p ON p.id=rp.permission_id WHERE r.code='REVIEWER' AND p.code='community:moderate'")).isEqualTo(1);
        assertThat(number("SELECT COUNT(*) FROM science_resources")).isZero();
        assertThat(number("SELECT COUNT(*) FROM flyway_schema_history WHERE success=1")).isEqualTo(25);
    }
    @Test void freshV19HasNoInventedProfessionalQualification()throws Exception{
        migrate(null);
        assertThat(number("SELECT COUNT(*) FROM professional_authorizations")).isZero();
        assertThat(number("SELECT COUNT(*) FROM professional_domains")).isEqualTo(12);
        assertThat(number("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name<>'flyway_schema_history'")).isEqualTo(129);
    }
    @Test void v32AddsSeparateCatalogWithoutRenamingLegacyDomainsOrGrantingNewScopes()throws Exception{
        migrate("31");
        sql("INSERT INTO sys_users(id,username,password_hash,nickname) VALUES(930001,'v32_old_reviewer','unused','Historical reviewer'),(930002,'v32_old_verifier','unused','Historical verifier')");
        sql("INSERT INTO professional_domains(id,code,name,keywords,active) VALUES(930001,'fixture-v32-legacy','Workflow fixture preserved',JSON_ARRAY('existing keyword'),1)");
        sql("INSERT INTO professional_authorizations(user_id,domain_id,operation,starts_at,expires_at,status,evidence,verified_by) VALUES(930001,930001,'SCIENCE_REVIEW',UTC_TIMESTAMP(3)-INTERVAL 1 DAY,UTC_TIMESTAMP(3)+INTERVAL 1 DAY,'ACTIVE','Original grant evidence',930002)");
        migrate(null);migrate(null);
        assertThat(string("SELECT name FROM professional_domains WHERE id=930001")).isEqualTo("Workflow fixture preserved");
        assertThat(string("SELECT JSON_UNQUOTE(JSON_EXTRACT(keywords,'$[0]')) FROM professional_domains WHERE id=930001")).isEqualTo("existing keyword");
        assertThat(number("SELECT active FROM professional_domains WHERE id=930001")).isEqualTo(1);
        assertThat(number("SELECT COUNT(*) FROM professional_domains WHERE code LIKE 'tcm-%'")).isEqualTo(12);
        assertThat(number("SELECT COUNT(*) FROM professional_domains WHERE code LIKE 'tcm-%' AND JSON_LENGTH(keywords)=0")).isEqualTo(12);
        assertThat(number("SELECT COUNT(*) FROM professional_authorizations WHERE domain_id<>930001")).isZero();
        assertThat(string("SELECT evidence FROM professional_authorizations WHERE domain_id=930001")).isEqualTo("Original grant evidence");
    }
}
