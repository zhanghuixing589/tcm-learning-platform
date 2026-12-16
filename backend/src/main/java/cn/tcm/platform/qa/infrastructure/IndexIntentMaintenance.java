package cn.tcm.platform.qa.infrastructure;

import cn.tcm.platform.qa.application.IndexLegacyJobs;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import java.time.*;

/** Optional SQL maintenance only; never claims or executes an indexing attempt. */
@Component
@ConditionalOnProperty(name={"tcm.jobs.enabled","tcm.index.jobs-enabled"},havingValue="true")
public final class IndexIntentMaintenance implements SmartLifecycle {
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger(IndexIntentMaintenance.class);
    private final IndexLegacyJobs jobs;private final ThreadPoolTaskScheduler scheduler=new ThreadPoolTaskScheduler();private volatile boolean running;
    public IndexIntentMaintenance(IndexLegacyJobs jobs){this.jobs=jobs;}
    public void start(){scheduler.setPoolSize(1);scheduler.setDaemon(true);scheduler.setThreadNamePrefix("index-intent-");scheduler.initialize();scheduler.scheduleWithFixedDelay(this::maintain,Instant.now().plusSeconds(30),Duration.ofSeconds(30));running=true;}
    public void stop(){scheduler.shutdown();running=false;}
    public boolean isRunning(){return running;}
    public void maintain(){try{jobs.normalize(50);}catch(RuntimeException unavailable){LOG.warn("Index intent maintenance deferred: SQL transaction unavailable");}}
}
