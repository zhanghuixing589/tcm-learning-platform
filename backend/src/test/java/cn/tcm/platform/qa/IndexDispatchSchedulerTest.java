package cn.tcm.platform.qa;

import cn.tcm.platform.qa.infrastructure.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.TaskScheduler;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class IndexDispatchSchedulerTest {
    private ApplicationContextRunner runner(){return new ApplicationContextRunner().withUserConfiguration(IndexRedisConfiguration.class,IndexDispatchScheduler.class,IndexIntentMaintenance.class).withBean(IndexDispatchRepository.class,()->mock(IndexDispatchRepository.class)).withBean(cn.tcm.platform.qa.application.IndexLegacyJobs.class,()->mock(cn.tcm.platform.qa.application.IndexLegacyJobs.class));}
    @Test void defaultsAndGlobalJobsSwitchPreventRelayCreation(){
        runner().run(c->{assertThat(c).doesNotHaveBean(IndexDispatchRelay.class);assertThat(c).doesNotHaveBean(IndexIntentMaintenance.class);});
        runner().withPropertyValues("tcm.index.jobs-enabled=true","tcm.jobs.enabled=false").run(c->assertThat(c).doesNotHaveBean(IndexDispatchRelay.class));
    }
    @Test void enabledRelayRequiresHashAndDoesNotReplaceSourceTaskScheduler(){
        var enabled=runner().withPropertyValues("tcm.index.jobs-enabled=true","tcm.jobs.enabled=true","tcm.index.redis.streams-enabled=true","tcm.index.redis.streams.username=synthetic","tcm.index.redis.streams.password=synthetic-secret-password");
        enabled.run(c->assertThat(c).hasFailed());
        enabled.withPropertyValues("tcm.index.config-hash="+"a".repeat(64)).run(c->{assertThat(c).hasNotFailed();assertThat(c).hasSingleBean(IndexDispatchRelay.class);assertThat(c).doesNotHaveBean(TaskScheduler.class);assertThat(c).hasSingleBean(IndexIntentMaintenance.class);c.getBean(IndexIntentMaintenance.class).maintain();verify(c.getBean(cn.tcm.platform.qa.application.IndexLegacyJobs.class)).normalize(50);});
    }
}
