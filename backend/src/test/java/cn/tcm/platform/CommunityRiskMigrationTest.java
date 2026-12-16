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
class CommunityRiskMigrationTest {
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
        schema="risk_migration_"+UUID.randomUUID().toString().replace("-", "");
        admin.createStatement().execute("CREATE DATABASE `"+schema+"` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
        url=serverUrl+schema+options;
        db=DriverManager.getConnection(url,"root","");
    }
    @AfterEach void dropOnlyOwnedSchema() throws Exception {
        if(db!=null) db.close();
        if(admin!=null) {
            try {
                if(schema!=null && schema.matches("risk_migration_[a-f0-9]{32}"))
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
    private boolean columnExists(String table,String column) throws SQLException {
        return number("SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='"+table+"' AND column_name='"+column+"'")==1;
    }
    @Test void upgradeFromV28PreservesExistingRowsAndUsesTypedRiskVersionKeys() throws Exception {
        migrate("28");
        sql("INSERT INTO sys_users(id,username,password_hash,nickname) VALUES(901,'risk_migration_owner','unused','Owner')");
        sql("INSERT INTO content_resources(id,resource_type,owner_id) VALUES(910,'POST',901),(911,'POST',901)");
        sql("INSERT INTO content_revisions(id,resource_id,version_no,title,body,created_by) VALUES(920,910,1,'one','fixed old body',901),(921,911,1,'two','other body',901)");
        sql("INSERT INTO user_notifications(user_id,event_key,kind,title,body) VALUES(901,'risk:old','OLD','Prior notice','Prior body')");
        migrate(null);
        assertThat(string("SELECT body FROM content_revisions WHERE id=920")).isEqualTo("fixed old body");
        assertThat(number("SELECT COUNT(*) FROM user_notifications WHERE user_id=901 AND event_key='risk:old'")).isEqualTo(1);
        assertThat(number("SELECT COUNT(*) FROM community_governance_policies")).isEqualTo(1);
        assertThat(columnExists("content_resources","candidate_revision_id")).isTrue();
        assertThat(columnExists("community_comments","public_floor")).isTrue();
        sql("UPDATE content_resources SET candidate_revision_id=920 WHERE id=910");
        assertThatThrownBy(()->sql("UPDATE content_resources SET candidate_revision_id=921 WHERE id=910")).isInstanceOf(SQLException.class);
        sql("INSERT INTO community_post_profiles(resource_id,section_id) SELECT 910,id FROM community_sections WHERE code='purpose-discussion'");
        sql("INSERT INTO community_comments(id,resource_id,user_id) VALUES(950,910,901)");
        assertThat(number("SELECT public_floor FROM community_comments WHERE id=950")).isEqualTo(1);
        assertThatThrownBy(()->sql("UPDATE community_comments SET public_floor=2 WHERE id=950")).isInstanceOf(SQLException.class);
        sql(evaluation(940,910,920,1,null));
        assertThatThrownBy(()->sql(evaluation(941,910,921,1,null))).isInstanceOf(SQLException.class);
        assertThatThrownBy(()->sql(evaluation(942,910,920,2,940L))).isInstanceOf(SQLException.class);
        sql("UPDATE community_risk_evaluations SET active=0,status='SUPERSEDED' WHERE id=940");
        sql(evaluation(943,910,920,2,940L));
        assertThatThrownBy(()->sql(evaluation(944,911,921,2,940L))).isInstanceOf(SQLException.class);
        sql("INSERT INTO community_rule_hits(evaluation_id,rule_key,rule_snapshot,evidence_snapshot,action,excepted) VALUES(943,'fixture',JSON_OBJECT(),JSON_ARRAY(),'HOLD',0)");
        assertThatThrownBy(()->sql("INSERT INTO community_rule_hits(evaluation_id,rule_key,rule_snapshot,evidence_snapshot,action,excepted) VALUES(943,'fixture',JSON_OBJECT(),JSON_ARRAY(),'HOLD',0)")).isInstanceOf(SQLException.class);
        assertThat(number("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name<>'flyway_schema_history'")).isEqualTo(139);
        assertThat(number("SELECT COUNT(*) FROM flyway_schema_history WHERE success=1")).isEqualTo(36);
    }
    @Test void emptySchemaStartsWithEmptyRulesAndSeparatedConfigurationPermission() throws Exception {
        migrate(null);
        assertThat(number("SELECT JSON_LENGTH(config,'$.rules') FROM community_governance_policies WHERE version_no=1")).isZero();
        assertThat(number("SELECT COUNT(*) FROM community_risk_evaluations")).isZero();
        assertThat(number("SELECT COUNT(*) FROM sys_role_permissions rp JOIN sys_roles r ON r.id=rp.role_id JOIN sys_permissions p ON p.id=rp.permission_id WHERE p.code='community:risk-policy:manage' AND r.code='ADMIN'")).isEqualTo(1);
        assertThat(number("SELECT COUNT(*) FROM sys_role_permissions rp JOIN sys_roles r ON r.id=rp.role_id JOIN sys_permissions p ON p.id=rp.permission_id WHERE p.code='community:risk-policy:manage' AND r.code<>'ADMIN'")).isZero();
        assertThatThrownBy(()->sql("INSERT INTO community_governance_policy_heads(id,policy_id) SELECT 2,id FROM community_governance_policies LIMIT 1")).isInstanceOf(SQLException.class);
    }
    private String evaluation(long id,long resource,long revision,int generation,Long prior) {
        return "INSERT INTO community_risk_evaluations(id,policy_id,policy_head_version,target_kind,resource_id,resource_revision_id,submitted_by,generation,supersedes_id,disposition,review_class,status,content_sha256,policy_snapshot,result_snapshot) SELECT "+id+",policy_id,lock_version,'POST',"+resource+","+revision+",901,"+generation+","+prior+",'HOLD','ORDINARY','HELD',REPEAT('a',64),JSON_OBJECT(),JSON_OBJECT() FROM community_governance_policy_heads WHERE id=1";
    }
}
