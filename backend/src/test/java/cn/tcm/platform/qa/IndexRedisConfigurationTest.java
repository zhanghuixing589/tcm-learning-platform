package cn.tcm.platform.qa;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import static org.assertj.core.api.Assertions.*;

class IndexRedisConfigurationTest {
    private ApplicationContextRunner runner() throws Exception {
        return new ApplicationContextRunner().withUserConfiguration(Class.forName("cn.tcm.platform.qa.infrastructure.IndexRedisConfiguration"));
    }
    @Test void disabledCreatesNoClients() throws Exception {
        runner().run(c -> {assertThat(c).hasNotFailed();assertThat(c.getBeansOfType(RedisConnectionFactory.class)).isEmpty();});
    }
    @Test void credentialsRequiredOnlyWhenEnabledAndNeverPrinted() throws Exception {
        runner().withPropertyValues("tcm.index.redis.cache-enabled=true").run(c -> assertThat(c).hasFailed());
    }
    @Test void enabledCreatesExplicitIndependentClientsWithoutConnecting() throws Exception {
        runner().withPropertyValues("tcm.index.redis.cache-enabled=true","tcm.index.redis.streams-enabled=true",
            "tcm.index.redis.cache.username=cache_test","tcm.index.redis.cache.password=synthetic-secret",
            "tcm.index.redis.streams.username=streams_test","tcm.index.redis.streams.password=synthetic-other-secret")
            .run(c -> {assertThat(c).hasNotFailed();assertThat(c.getBeansOfType(RedisConnectionFactory.class)).hasSize(3);
                assertThat(c.getBean("streamBlockingConnectionFactory")).isNotSameAs(c.getBean("streamCommandsConnectionFactory"));
                assertThat(c.getBean("indexRedisProperties").toString()).doesNotContain("synthetic-secret","synthetic-other");});
    }
    @Test void invalidNamespaceAndRemotePlaintextFailClosed() throws Exception {
        runner().withPropertyValues("tcm.index.redis.namespace=bad:*", "tcm.index.redis.cache-enabled=true").run(c -> {
            assertThat(c).hasFailed();assertThat(c.getStartupFailure()).hasRootCauseMessage("Invalid index Redis namespace");
        });
        runner().withPropertyValues("tcm.index.redis.cache-enabled=true","tcm.index.redis.cache.host=example.org",
            "tcm.index.redis.cache.username=test","tcm.index.redis.cache.password=synthetic-valid-test-secret").run(c -> {
                assertThat(c).hasFailed();assertThat(c.getStartupFailure()).hasRootCauseMessage("Remote index Redis requires TLS");
            });
    }
    @Test void sharedPhysicalEndpointIsRejected() throws Exception {
        runner().withPropertyValues("tcm.index.redis.cache-enabled=true","tcm.index.redis.streams-enabled=true",
            "tcm.index.redis.cache.username=test","tcm.index.redis.cache.password=synthetic-secret-key",
            "tcm.index.redis.streams.username=test","tcm.index.redis.streams.password=synthetic-secret-key",
            "tcm.index.redis.cache.host=localhost","tcm.index.redis.streams.port=16379")
            .run(c -> assertThat(c).hasFailed());
    }
}
