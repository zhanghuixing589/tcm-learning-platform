package cn.tcm.platform;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.concurrent.TimeUnit;
import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named="TCM_M2_BROWSER",matches="1")
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
        "tcm.messaging.enabled=true","tcm.jobs.enabled=false","tcm.index.jobs-enabled=false",
        "tcm.security.allowed-origins=http://127.0.0.1:19449"})
class DirectMessageBrowserTest {
    @LocalServerPort int port;
    @Autowired JdbcTemplate db;
    @Autowired org.springframework.security.crypto.password.PasswordEncoder encoder;

    @Test void isolatedDesktopAndMobile() throws Exception {
        assertThat(db.queryForObject("SELECT DATABASE()",String.class))
                .matches("qa_q0_[a-f0-9]{32}").isEqualTo(System.getenv("TCM_QA_TEST_SCHEMA"));
        var browser=new ProcessBuilder("node","../frontend/e2e/messaging-m2.cjs",Integer.toString(port)).inheritIO()
                .redirectInput(ProcessBuilder.Redirect.PIPE);
        browser.environment().keySet().removeIf(k->k.matches("(?i).*(SECRET|PASSWORD|KEY|TOKEN|DATASOURCE).*"));
        String account="m7_"+java.util.UUID.randomUUID().toString().substring(0,8);
        String password=java.util.UUID.randomUUID()+"Aa7!";
        db.update("INSERT INTO sys_users(username,password_hash,nickname) VALUES(?,?,'公告测试')",account,encoder.encode(password));
        long recipient=db.queryForObject("SELECT id FROM sys_users WHERE username=?",Long.class,account);
        db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code IN ('LEARNER','ADMIN')",recipient);
        db.update("""
            INSERT INTO user_notifications(user_id,event_key,kind,title,body,priority,requires_ack,announcement_version_id)
            VALUES(?,'fixture:urgent','EMERGENCY_MAINTENANCE','紧急维护演练','仅限隔离验证','URGENT',1,775)
            """,recipient);
        var process=browser.start();
        try {
            try(var input=process.outputWriter(java.nio.charset.StandardCharsets.UTF_8)){
                input.write(account+" "+password);
            }
            assertThat(process.waitFor(720,TimeUnit.SECONDS)).isTrue();
            assertThat(process.exitValue()).isZero();
        } finally { if(process.isAlive()) process.destroyForcibly(); }
    }
}
