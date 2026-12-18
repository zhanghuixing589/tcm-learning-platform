package cn.tcm.platform.qa;

import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.transaction.TestTransaction;
import static org.assertj.core.api.Assertions.assertThat;

/** Run alone via test-qa-isolated. The disposable schema is dropped by its owner. */
@EnabledIfEnvironmentVariable(named="TCM_Q4_BROWSER",matches="1")
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
    "tcm.jobs.enabled=false","tcm.index.jobs-enabled=false","tcm.security.allowed-origins=http://127.0.0.1:19448"})
class QaBrowserAcceptanceTest extends IndexBusinessFixture {
    @LocalServerPort int port;
    @Test void liveAnswerAndRefusal()throws Exception{
        assertThat(db.queryForObject("SELECT DATABASE()",String.class)).isEqualTo(System.getenv("TCM_QA_TEST_SCHEMA"));
        db.update("UPDATE source_documents SET public_reading_allowed=1 WHERE id=?",DOCUMENT);
        db.update("UPDATE source_reading_editions SET reading_modes=JSON_ARRAY('PLAIN_TEXT') WHERE id=81006");
        db.update("UPDATE source_reading_units SET reading_modes=JSON_ARRAY('PLAIN_TEXT') WHERE id=81007");
        TestTransaction.flagForCommit();
        TestTransaction.end();
        var browser=new ProcessBuilder("node","../frontend/e2e/q4-live.cjs",Integer.toString(port)).inheritIO();
        browser.environment().keySet().removeIf(k->k.matches("(?i).*(SECRET|PASSWORD|KEY|TOKEN|DATASOURCE).*"));
        var process=browser.start();
        try{
            assertThat(process.waitFor(125,TimeUnit.SECONDS)).isTrue();
            assertThat(process.exitValue()).isZero();
        }finally{if(process.isAlive())process.destroyForcibly();}
        assertThat(scalar("SELECT COUNT(*) FROM qa_runs WHERE status='SUCCEEDED'")).isEqualTo(1);
        assertThat(scalar("SELECT COUNT(*) FROM qa_runs WHERE status='REFUSED'")).isEqualTo(1);
        assertThat(scalar("SELECT COUNT(*) FROM qa_saved_answers")).isEqualTo(1);
        assertThat(scalar("SELECT COUNT(*) FROM qa_feedback WHERE rating='HELPFUL'")).isEqualTo(1);
    }
}
