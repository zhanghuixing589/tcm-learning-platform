package cn.tcm.platform.qa;

import cn.tcm.platform.qa.infrastructure.IndexRedisStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.DynamicPropertyRegistry;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Must be invoked with the UUID MySQL isolation wrapper, never a production datasource. */
@SpringBootTest(properties={"tcm.jobs.enabled=false","spring.datasource.hikari.maximum-pool-size=3",
    "tcm.index.redis.cache-enabled=true","tcm.index.redis.cache.port=1",
    "tcm.index.redis.cache.username=fixture","tcm.index.redis.cache.password=synthetic-test-secret",
    "tcm.index.redis.streams-enabled=true","tcm.index.redis.streams.port=2",
    "tcm.index.redis.streams.username=fixture","tcm.index.redis.streams.password=synthetic-test-secret"})
@AutoConfigureMockMvc
@DirtiesContext(classMode=DirtiesContext.ClassMode.AFTER_CLASS)
class RedisApplicationAvailabilityIntegrationTest {
    @DynamicPropertySource static void isolatedDatasource(DynamicPropertyRegistry properties) {
        String schema=System.getenv("TCM_QA_TEST_SCHEMA"),url=System.getenv("SPRING_DATASOURCE_URL");
        if(schema==null||!schema.matches("qa_q0_[a-f0-9]{32}")||url==null
            ||!url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/"+schema+"\\?.*"))
            throw new IllegalStateException("Use test-qa-isolated.ps1 for application availability acceptance");
        properties.add("spring.datasource.url",()->url);
    }
    @Autowired MockMvc mvc;
    @Autowired IndexRedisStatus redis;
    @Test void unavailableRedisDoesNotBlockWholeApplicationHealth() throws Exception {
        assertThat(redis.check()).containsEntry("cache","DEGRADED").containsEntry("streams","DEGRADED");
        for(String path:new String[]{"/actuator/health","/actuator/health/liveness","/actuator/health/readiness"})
            mvc.perform(get(path)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
    }
    @Test void ordinaryPublicCapabilityAndAuthenticationStillWork() throws Exception {
        mvc.perform(get("/api/v1/capabilities")).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.qa.available").value(true))
            .andExpect(jsonPath("$.data.qa.sessionApi").value(true))
            .andExpect(jsonPath("$.data.qa.code").value("OK"));
        mvc.perform(get("/api/v1/admin/jobs")).andExpect(status().isUnauthorized());
    }
}
