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
class CommunityGovernanceMigrationTest {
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
        schema="governance_migration_"+UUID.randomUUID().toString().replace("-", "");
        admin.createStatement().execute("CREATE DATABASE `"+schema+"` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
        url=serverUrl+schema+options;
        db=DriverManager.getConnection(url,"root","");
    }
    @AfterEach void dropOnlyOwnedSchema() throws Exception {
        if(db!=null) db.close();
        if(admin!=null) {
            try {
                if(schema!=null && schema.matches("governance_migration_[a-f0-9]{32}"))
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
    @Test void upgradeFromV27PreservesIntakeAndAddsWorkflowConstraints() throws Exception {
        migrate("27");
        sql("INSERT INTO sys_users(id,username,password_hash,nickname) VALUES(901,'g2_owner','unused','Owner'),(902,'g2_reporter','unused','Reporter'),(903,'g2_governor','unused','Governor')");
        sql("INSERT INTO content_resources(id,resource_type,owner_id) VALUES(910,'POST',901),(911,'POST',901)");
        sql("INSERT INTO content_revisions(id,resource_id,version_no,title,body,created_by) VALUES(920,910,1,'one','fixed public',901),(921,911,1,'two','fixed other',901)");
        sql("INSERT INTO community_post_profiles(resource_id,section_id) SELECT 910,id FROM community_sections WHERE code='purpose-discussion'");
        sql("INSERT INTO community_post_profiles(resource_id,section_id) SELECT 911,id FROM community_sections WHERE code='purpose-discussion'");
        sql("INSERT INTO community_governance_cases(id,resource_id,resource_revision_id) VALUES(940,910,920),(941,911,921)");
        sql("INSERT INTO community_reports(id,reporter_id,resource_id,resource_revision_id,case_id,snapshot_status,reason_code,description) VALUES(930,902,910,920,940,'BOUND','OTHER','fixed evidence')");
        sql("INSERT INTO user_notifications(id,user_id,event_key,kind,title,body,relative_path) VALUES(960,901,'legacy-g2','LEGACY','Legacy notice','Preserved material','/account')");
        migrate(null);
        assertThat(string("SELECT description FROM community_reports WHERE id=930")).isEqualTo("fixed evidence");
        assertThat(string("SELECT body FROM user_notifications WHERE id=960")).isEqualTo("Preserved material");
        assertThat(number("SELECT COUNT(*) FROM community_reports WHERE id=930 AND case_id=940 AND resource_revision_id=920")).isEqualTo(1);
        sql("INSERT INTO community_governance_decisions(id,case_id,sequence_no,actor_id,author_id,decision_kind,action,scope,reason_code,public_summary,reason_text,policy_basis,risk_reason,conflict_free,created_at) VALUES(950,940,1,903,901,'INITIAL','HIDE','VERSION','OTHER','Public summary','Private basis','v1','Ordinary',1,UTC_TIMESTAMP(3))");
        assertThatThrownBy(()->sql("UPDATE community_governance_cases SET current_decision_id=950 WHERE id=941")).isInstanceOf(SQLException.class);
        assertThatThrownBy(()->sql("INSERT INTO community_content_restrictions(case_id,decision_id,resource_id,resource_revision_id,scope,created_at) VALUES(940,950,911,921,'VERSION',UTC_TIMESTAMP(3))")).isInstanceOf(SQLException.class);
        sql("INSERT INTO community_appeals(id,case_id,decision_id,round_no,applicant_id,reason,evidence,created_at) VALUES(970,940,950,1,901,'reason','new facts',UTC_TIMESTAMP(3))");
        assertThatThrownBy(()->sql("INSERT INTO community_appeals(case_id,decision_id,round_no,applicant_id,reason,evidence,created_at) VALUES(941,950,2,901,'reason','facts',UTC_TIMESTAMP(3))")).isInstanceOf(SQLException.class);
        assertThatThrownBy(()->sql("INSERT INTO community_appeals(case_id,decision_id,round_no,applicant_id,reason,evidence,created_at) VALUES(940,950,3,901,'reason','facts',UTC_TIMESTAMP(3))")).isInstanceOf(SQLException.class);
        assertThatThrownBy(()->sql("INSERT INTO community_governance_events(case_id,actor_id,event_type,appeal_id,payload,created_at) VALUES(941,903,'WRONG_APPEAL',970,'{}',UTC_TIMESTAMP(3))")).isInstanceOf(SQLException.class);
        assertThat(number("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name<>'flyway_schema_history'")).isEqualTo(159);
        assertThat(number("SELECT COUNT(*) FROM flyway_schema_history WHERE success=1")).isEqualTo(45);
    }
    @Test void emptySchemaIncludesAllWorkflowTablesAndNoInventedDecisions() throws Exception {
        migrate(null);
        assertThat(number("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name IN ('community_governance_decisions','community_content_restrictions','community_appeals','community_appeal_intake_requests','community_correction_requests','community_governance_events','community_case_recusals')")).isEqualTo(7);
        assertThat(number("SELECT COUNT(*) FROM community_governance_decisions")).isZero();
    }
}
