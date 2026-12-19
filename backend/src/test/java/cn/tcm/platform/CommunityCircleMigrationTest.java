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
class CommunityCircleMigrationTest {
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
        schema="circle_migration_"+UUID.randomUUID().toString().replace("-", "");
        admin.createStatement().execute("CREATE DATABASE `"+schema+"` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
        url=serverUrl+schema+options;
        db=DriverManager.getConnection(url,"root","");
    }
    @AfterEach void dropOnlyOwnedSchema() throws Exception {
        if(db!=null) db.close();
        if(admin!=null) {
            try {
                if(schema!=null && schema.matches("circle_migration_[a-f0-9]{32}"))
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

    @Test void upgradeFromV32PreservesPostsSectionsAndAddsIndependentCircles() throws Exception {
        migrate("32");
        sql("INSERT INTO sys_users(id,username,password_hash,nickname) VALUES(901,'g4_upgrade','unused','Owner')");
        sql("INSERT INTO content_resources(id,resource_type,owner_id) VALUES(910,'POST',901)");
        sql("INSERT INTO content_revisions(id,resource_id,version_no,title,body,revision_state,created_by) VALUES(920,910,1,'Existing post','Preserved body','APPROVED',901)");
        sql("UPDATE content_resources SET published_revision_id=920,visibility_status='PUBLISHED',published_at=UTC_TIMESTAMP(3) WHERE id=910");
        sql("INSERT INTO community_post_profiles(resource_id,section_id) SELECT 910,id FROM community_sections WHERE code='purpose-discussion'");
        long sections=number("SELECT COUNT(*) FROM community_sections"),topics=number("SELECT COUNT(*) FROM community_topics");
        migrate(null);
        assertThat(number("SELECT COUNT(*) FROM community_sections")).isEqualTo(sections);
        assertThat(number("SELECT COUNT(*) FROM community_topics")).isEqualTo(topics);
        assertThat(string("SELECT body FROM content_revisions WHERE id=920")).isEqualTo("Preserved body");
        assertThat(number("SELECT COUNT(*) FROM community_post_profiles WHERE resource_id=910 AND circle_id IS NULL AND circle_pinned=0 AND circle_pin_version=0")).isEqualTo(1);
        assertThat(number("SELECT COUNT(*) FROM community_circles")).isZero();
        assertThat(number("SELECT policy_id FROM community_circle_policy_head WHERE id=1")).isEqualTo(1);
        sql("INSERT INTO community_circles(name,normalized_name,description,rules_text,theme,creator_id,owner_id,policy_id,observation_started_at) VALUES('One','one','','','Study',901,901,1,UTC_TIMESTAMP(3))");
        assertThatThrownBy(()->sql("INSERT INTO community_circles(name,normalized_name,description,rules_text,theme,creator_id,owner_id,policy_id,observation_started_at) VALUES('Duplicate','one','','','Study',901,901,1,UTC_TIMESTAMP(3))")).isInstanceOf(SQLException.class);
        assertThatThrownBy(()->sql("UPDATE community_post_profiles SET circle_id=99999 WHERE resource_id=910")).isInstanceOf(SQLException.class);
        assertThatThrownBy(()->sql("UPDATE community_circles SET lifecycle='INVALID'")).isInstanceOf(SQLException.class);
        assertThatThrownBy(()->sql("UPDATE community_circles SET owner_id=NULL")).isInstanceOf(SQLException.class);
    }
    @Test void emptySchemaContainsSevenCircleTablesAndNoInventedMemberships() throws Exception {
        migrate(null);
        assertThat(number("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name<>'flyway_schema_history'")).isEqualTo(139);
        assertThat(number("SELECT COUNT(*) FROM flyway_schema_history WHERE success=1")).isEqualTo(37);
        assertThat(number("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name IN ('community_circles','community_circle_policies','community_circle_policy_head','community_circle_members','community_circle_applications','community_circle_evaluations','community_circle_events')")).isEqualTo(7);
        assertThat(number("SELECT COUNT(*) FROM community_circle_members")).isZero();
    }
}
