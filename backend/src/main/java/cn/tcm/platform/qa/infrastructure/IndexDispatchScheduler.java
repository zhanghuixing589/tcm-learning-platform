package cn.tcm.platform.qa.infrastructure;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.context.SmartLifecycle;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import java.time.Duration;

/** Optional relay only; there is no consumer, model call or source-job executor here. */
@Configuration(proxyBeanMethods=false)
@ConditionalOnProperty(name={"tcm.jobs.enabled","tcm.index.jobs-enabled"},havingValue="true")
public class IndexDispatchScheduler {
    @Bean IndexDispatchRelay indexDispatchRelay(IndexDispatchRepository repository,IndexRedisProperties properties,
        @Qualifier("streamCommandsRedisTemplate") StringRedisTemplate redis,Environment environment){
        if(!properties.streamsEnabled())throw new IllegalArgumentException("Index relay requires Streams");
        return new IndexDispatchRelay(repository,new IndexStreamPublisher(redis),environment.getProperty("tcm.index.config-hash",""));
    }
    @Bean RelayTick indexRelayTick(IndexDispatchRelay relay,Environment environment){return new RelayTick(relay,environment.getProperty("tcm.index.relay-delay-ms",Long.class,1000L));}
    static final class RelayTick implements SmartLifecycle {
        private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger(RelayTick.class);
        private final IndexDispatchRelay relay;
        private final ThreadPoolTaskScheduler scheduler=new ThreadPoolTaskScheduler();
        private final long delay;private volatile boolean running;
        RelayTick(IndexDispatchRelay relay,long delay){if(delay<1||delay>60000)throw new IllegalArgumentException("Invalid relay delay");this.relay=relay;this.delay=delay;}
        public void start(){scheduler.setPoolSize(1);scheduler.setDaemon(true);scheduler.setThreadNamePrefix("index-dispatch-");scheduler.initialize();scheduler.scheduleWithFixedDelay(this::publish,Duration.ofMillis(delay));running=true;}
        public void stop(){scheduler.shutdown();running=false;}
        public boolean isRunning(){return running;}
        public void publish(){
            try{relay.tick();}catch(RuntimeException error){LOG.warn("Index relay deferred: database or transport unavailable");}
        }
    }
}
