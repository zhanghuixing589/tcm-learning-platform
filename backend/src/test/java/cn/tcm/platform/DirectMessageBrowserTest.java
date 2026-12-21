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

    @Test void isolatedDesktopAndMobile() throws Exception {
        assertThat(db.queryForObject("SELECT DATABASE()",String.class))
                .matches("qa_q0_[a-f0-9]{32}").isEqualTo(System.getenv("TCM_QA_TEST_SCHEMA"));
        var browser=new ProcessBuilder("node","../frontend/e2e/messaging-m2.cjs",Integer.toString(port)).inheritIO();
        browser.environment().keySet().removeIf(k->k.matches("(?i).*(SECRET|PASSWORD|KEY|TOKEN|DATASOURCE).*"));
        var process=browser.start();
        try {
            assertThat(process.waitFor(140,TimeUnit.SECONDS)).isTrue();
            assertThat(process.exitValue()).isZero();
        } finally { if(process.isAlive()) process.destroyForcibly(); }
    }
}
