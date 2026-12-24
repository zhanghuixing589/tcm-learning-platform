package cn.tcm.platform;

import cn.tcm.platform.messaging.domain.ConversationPair;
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
class MessagingMigrationTest {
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
        schema="msg_m1_"+UUID.randomUUID().toString().replace("-", "");
        admin.createStatement().execute("CREATE DATABASE `"+schema+"` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
        url=serverUrl+schema+options;
        db=DriverManager.getConnection(url,"root","");
    }
    @AfterEach void dropOnlyOwnedSchema() throws Exception {
        if(db!=null) db.close();
        if(admin!=null) {
            try {
                if(schema!=null && schema.matches("msg_m1_[a-f0-9]{32}"))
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
    private void users() throws SQLException {
        sql("INSERT INTO sys_users(id,username,password_hash,nickname) VALUES "
                + "(901,'m1_a','unused','A'),(902,'m1_b','unused','B'),(903,'m1_c','unused','C')");
    }

    @Test void upgradePreservesLegacyRecipientsTargetsAndAppealClock() throws Exception {
        migrate("37");
        users();
        sql("INSERT INTO content_resources(id,resource_type,owner_id) VALUES(910,'POST',901)");
        sql("INSERT INTO content_revisions(id,resource_id,version_no,title,body,created_by) VALUES(920,910,1,'one','fixed',901)");
        sql("INSERT INTO science_resources(id,submitted_by) VALUES(930,901)");
        sql("INSERT INTO community_governance_cases(id,resource_id,resource_revision_id) VALUES(940,910,920)");
        sql("INSERT INTO user_notifications(id,user_id,event_key,kind,title,body,resource_id,science_resource_id,created_at,read_at) VALUES "
                + "(960,901,'original','LEGACY','title','body',910,NULL,'2026-12-19 12:00:00.123','2026-12-20 02:00:00'),"
                + "(961,902,'original','SCIENCE','science','review',NULL,930,'2026-12-20 12:00:00',NULL)");
        sql("INSERT INTO community_governance_decisions(id,case_id,sequence_no,actor_id,author_id,decision_kind,action,scope,"
                + "reason_code,public_summary,reason_text,policy_basis,risk_reason,conflict_free,author_notification_id,appeal_deadline,created_at)"
                + " VALUES(950,940,1,903,901,'INITIAL','HIDE','VERSION','OTHER','summary','reason','v1','risk',1,960,"
                + "'2026-12-25 16:00:00','2026-12-19 12:00:00.123')");
        String snapshot = "SELECT GROUP_CONCAT(CONCAT_WS('|',id,user_id,event_key,kind,title,body,resource_id,"
                + "science_resource_id,created_at,updated_at,read_at) ORDER BY id) FROM user_notifications";
        String before = string(snapshot);
        long permissions = number("SELECT COUNT(*) FROM sys_permissions");
        long grants = number("SELECT COUNT(*) FROM sys_role_permissions");
        migrate(null);
        migrate(null);
        assertThat(string(snapshot)).isEqualTo(before);
        assertThat(number("SELECT COUNT(*) FROM sys_permissions")).isEqualTo(permissions + 13);
        assertThat(number("SELECT COUNT(*) FROM sys_role_permissions")).isEqualTo(grants + 13);
        assertThat(number("SELECT COUNT(*) FROM sys_role_permissions rp JOIN sys_permissions p ON p.id=rp.permission_id "
                + "WHERE p.code LIKE 'message:%' OR p.code LIKE 'notification:%'")).isEqualTo(13);
        assertThat(number("SELECT COUNT(*) FROM sys_role_permissions rp JOIN sys_permissions p ON p.id=rp.permission_id "
                + "JOIN sys_roles r ON r.id=rp.role_id WHERE r.code='ADMIN' AND (p.code LIKE 'notification:%' "
                + "OR p.code IN ('message:risk-policy:manage','message:statistics:read'))")).isEqualTo(7);
        assertThat(number("SELECT COUNT(*) FROM sys_role_permissions rp JOIN sys_permissions p ON p.id=rp.permission_id "
                + "JOIN sys_roles r ON r.id=rp.role_id WHERE r.code='ADMIN' AND p.code IN "
                + "('message:case:manage','message:appeal:review','message:evidence:read','message:penalty:review','message:audit:read')")).isEqualTo(5);
        assertThat(number("SELECT COUNT(*) FROM user_message_settings")).isZero();
        assertThat(number("SELECT COUNT(*) FROM community_governance_decisions d JOIN user_notifications n "
                + "ON d.author_notification_id=n.id WHERE n.id=960 AND d.appeal_deadline='2026-12-25 16:00:00'")).isOne();
        rejected("DELETE FROM user_notifications WHERE id=960",1451);
        rejected("UPDATE user_notifications SET science_resource_id=930 WHERE id=960",3819);
        rejected("UPDATE user_notifications SET read_event_version=1 WHERE id=960",3819);
        rejected("INSERT INTO user_notifications(user_id,event_key,kind,title,body) VALUES(901,'original','TEST','t','b')",1062);
        sql("INSERT INTO user_notifications(user_id,event_key,kind,title,body) VALUES(901,'other','TEST','t','b')");
        assertThat(number("SELECT COUNT(*) FROM user_notifications WHERE hidden_at IS NULL AND category IS NULL "
                + "AND priority='NORMAL' AND requires_ack=0 AND event_version=0 AND read_event_version=0")).isEqualTo(3);
    }

    private void rejected(String statement, int code) {
        assertThatThrownBy(() -> sql(statement)).isInstanceOfSatisfying(SQLException.class,
                failure -> assertThat(failure.getErrorCode()).isEqualTo(code));
    }

    @Test void emptyDatabaseEnforcesMembershipSequenceRequestsAndPrivateDefaults() throws Exception {
        migrate(null);
        users();
        assertThat(number("SELECT COUNT(*) FROM flyway_schema_history WHERE success=1")).isEqualTo(49);
        assertThat(ConversationPair.of(902,901)).isEqualTo(ConversationPair.of(901,902));
        assertThatIllegalArgumentException().isThrownBy(() -> ConversationPair.of(901,901));
        sql("INSERT INTO user_message_settings(user_id) VALUES(901)");
        assertThat(number("SELECT COUNT(*) FROM user_message_settings WHERE dm_scope='EVERYONE' AND preview_enabled=0 "
                + "AND dm_sound=0 AND desktop_enabled=0 AND retention_mode='OFF' AND sync_head=0")).isOne();
        String pairs = "INSERT INTO dm_conversations(id,user_low_id,user_high_id,status) VALUES";
        sql(pairs + "(10,901,902,'REQUESTING'),(11,901,903,'ACTIVE')");
        rejected(pairs + "(12,901,902,'ACTIVE')",1062);
        rejected(pairs + "(12,902,901,'ACTIVE')",3819);
        String members = "INSERT INTO dm_participants(conversation_id,user_low_id,user_high_id,user_id) VALUES";
        sql(members + "(10,901,902,901),(10,901,902,902),(11,901,903,901),(11,901,903,903)");
        rejected(members + "(10,901,902,903)",3819);
        rejected(members + "(10,901,903,903)",1452);
        String messages = "INSERT INTO dm_messages(id,conversation_id,seq_no,sender_id,client_message_id,payload_hash,message_type) VALUES";
        sql(messages + "(1,10,1,901,'a',0x01,'TEXT'),(2,10,2,902,'b',0x02,'TEXT'),(3,11,1,903,'c',0x03,'TEXT')");
        rejected(messages + "(4,10,3,903,'d',0x01,'TEXT')",1452);
        rejected(messages + "(4,10,1,902,'d',0x01,'TEXT')",1062);
        rejected(messages + "(4,11,2,901,'a',0x01,'TEXT')",1062);
        rejected("UPDATE dm_messages SET reply_to_message_id=3 WHERE id=2",1452);
        sql("UPDATE dm_conversations SET last_seq=2,last_message_id=2,last_message_at=UTC_TIMESTAMP(3) WHERE id=10");
        rejected("UPDATE dm_conversations SET last_message_id=1 WHERE id=10",1452);
        rejected("INSERT INTO dm_message_hides(conversation_id,user_id,message_id) VALUES(10,903,1)",1452);
        String requests = "INSERT INTO dm_requests(conversation_id,sender_id,recipient_id,first_message_id) VALUES";
        sql(requests + "(10,901,902,1)");
        rejected(requests + "(10,902,901,2)",1062);
        sql("UPDATE dm_requests SET status='ACCEPTED',decided_at=UTC_TIMESTAMP(3) WHERE first_message_id=1");
        rejected(requests + "(10,901,902,2)",1452);
        sql(requests + "(10,902,901,2)");
        String block = "INSERT INTO user_blocks(blocker_id,blocked_id) VALUES(901,902)";
        sql(block);
        rejected(block,1062);
        sql("UPDATE user_blocks SET released_at=UTC_TIMESTAMP(3) WHERE blocker_id=901");
        sql(block);
        rejected("INSERT INTO dm_attachments(owner_id,conversation_id,message_id,object_key,media_type,byte_size,checksum,status)"
                + " VALUES(902,10,1,'wrong-owner','image/png',10,0x01,'BOUND')",1452);
        rejected("INSERT INTO dm_message_shares(message_id,target_type,target_id) VALUES(1,'PRIVATE',1)",3819);
    }
}
