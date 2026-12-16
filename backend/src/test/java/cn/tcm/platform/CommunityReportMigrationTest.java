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
class CommunityReportMigrationTest {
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
        schema="report_migration_"+UUID.randomUUID().toString().replace("-", "");
        admin.createStatement().execute("CREATE DATABASE `"+schema+"` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
        url=serverUrl+schema+options;
        db=DriverManager.getConnection(url,"root","");
    }
    @AfterEach void dropOnlyOwnedSchema() throws Exception {
        if(db!=null) db.close();
        if(admin!=null) {
            try {
                if(schema!=null && schema.matches("report_migration_[a-f0-9]{32}"))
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
    @Test void v26UpgradePreservesLegacyAndAddsBoundTargetConstraints() throws Exception {
        migrate("26");
        sql("INSERT INTO sys_users(id,username,password_hash,nickname) VALUES(901,'report_migration_owner','unused','Owner')");
        sql("INSERT INTO content_resources(id,resource_type,owner_id) VALUES(910,'POST',901),(911,'POST',901)");
        sql("INSERT INTO community_post_profiles(resource_id,section_id) SELECT 910,id FROM community_sections WHERE code='purpose-discussion'");
        sql("INSERT INTO community_post_profiles(resource_id,section_id) SELECT 911,id FROM community_sections WHERE code='purpose-discussion'");
        sql("INSERT INTO content_revisions(id,resource_id,version_no,title,body,created_by) VALUES(920,910,1,'one','public',901),(921,911,1,'two','other',901)");
        sql("INSERT INTO community_reports(id,reporter_id,resource_id,reason_code,description) VALUES(930,901,910,'OTHER','legacy material')");
        migrate(null);
        assertThat(string("SELECT snapshot_status FROM community_reports WHERE id=930")).isEqualTo("LEGACY_UNBOUND");
        assertThat(string("SELECT description FROM community_reports WHERE id=930")).isEqualTo("legacy material");
        assertThat(number("SELECT COUNT(*) FROM community_reports WHERE id=930 AND case_id IS NULL AND resource_revision_id IS NULL")).isEqualTo(1);
        sql("INSERT INTO community_governance_cases(id,resource_id,resource_revision_id) VALUES(940,910,920)");
        assertThatThrownBy(()->sql("INSERT INTO community_governance_cases(resource_id,resource_revision_id) VALUES(910,921)")).isInstanceOf(SQLException.class);
        assertThatThrownBy(()->sql("INSERT INTO community_governance_cases(resource_id,resource_revision_id) VALUES(910,920)")).isInstanceOf(SQLException.class);
        assertThatThrownBy(()->sql("INSERT INTO community_reports(reporter_id,resource_id,resource_revision_id,case_id,snapshot_status,reason_code) VALUES(901,911,921,940,'BOUND','OTHER')")).isInstanceOf(SQLException.class);
        assertThatThrownBy(()->sql("INSERT INTO community_reports(reporter_id,resource_id,case_id,snapshot_status,reason_code) VALUES(901,910,940,'BOUND','OTHER')")).isInstanceOf(SQLException.class);
        sql("INSERT INTO community_reports(id,reporter_id,resource_id,resource_revision_id,case_id,snapshot_status,reason_code) VALUES(931,901,910,920,940,'BOUND','OTHER')");
        assertThatThrownBy(()->sql("INSERT INTO community_report_events(case_id,report_id,actor_id,event_type) VALUES(941,931,901,'REPORT_RECEIVED')")).isInstanceOf(SQLException.class);
        assertThat(number("SELECT COUNT(*) FROM flyway_schema_history WHERE success=1")).isEqualTo(36);
    }
    @Test void emptySchemaHasNewTablesWithoutLegacyRewrites() throws Exception {
        migrate(null);
        assertThat(number("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name IN ('community_governance_cases','community_report_events')")).isEqualTo(2);
        assertThat(number("SELECT COUNT(*) FROM community_reports")).isZero();
    }
}
