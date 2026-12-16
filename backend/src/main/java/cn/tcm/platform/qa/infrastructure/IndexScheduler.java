package cn.tcm.platform.qa.infrastructure;

import cn.tcm.platform.qa.application.IndexJobs;
import org.springframework.context.SmartLifecycle;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;

/** Dedicated polling, maintenance, heartbeat and two execution slots; source parsing shares no executor. */
public final class IndexScheduler implements SmartLifecycle {
    public interface Work { void execute(IndexJobs.Lease lease) throws Exception; }
    private final IndexJobs jobs;private final IndexStreamConsumer consumer;private final Work work;
    private final ThreadPoolTaskScheduler poll=new ThreadPoolTaskScheduler(),maintenance=new ThreadPoolTaskScheduler(),heartbeats=new ThreadPoolTaskScheduler();
    private final ThreadPoolExecutor workers=new ThreadPoolExecutor(2,2,0,TimeUnit.SECONDS,new SynchronousQueue<>(),r->{var t=new Thread(r,"index-worker");t.setDaemon(true);return t;});
    private final ConcurrentMap<IndexJobs.Lease,Thread> active=new ConcurrentHashMap<>();private final Semaphore slots=new Semaphore(2);private volatile boolean running;
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger(IndexScheduler.class);
    public IndexScheduler(IndexJobs jobs,IndexStreamConsumer consumer,Work work){this.jobs=jobs;this.consumer=consumer;this.work=work;}
    private void init(ThreadPoolTaskScheduler scheduler,String name){scheduler.setPoolSize(1);scheduler.setDaemon(true);scheduler.setThreadNamePrefix(name);scheduler.initialize();}
    public void start(){init(poll,"index-poll-");init(maintenance,"index-recovery-");init(heartbeats,"index-heartbeat-");running=true;
        poll.scheduleWithFixedDelay(()->safe(()->{if(slots.availablePermits()>0){consumer.initialize();dispatch(consumer.read(slots.availablePermits()));}}),Duration.ofSeconds(1));
        maintenance.scheduleWithFixedDelay(()->safe(()->{jobs.recover();consumer.initialize();for(boolean remove:List.of(true,false)){if(slots.availablePermits()>0)dispatch(consumer.recover(remove,slots.availablePermits()));consumer.trim(remove);}}),Instant.now().plusSeconds(30),Duration.ofSeconds(30));
        heartbeats.scheduleWithFixedDelay(this::heartbeat,Duration.ofSeconds(20));
    }
    private void safe(Runnable action){try{if(running)action.run();}catch(RuntimeException unavailable){LOG.warn("Index execution deferred: SQL or transport unavailable");}}
    private void dispatch(List<org.springframework.data.redis.connection.stream.MapRecord<String,Object,Object>> records){
        for(var record:records){if(!running||!slots.tryAcquire())return;
            IndexJobs.Claim claim;try{claim=consumer.accept(record.getStream(),record.getId().getValue(),record.getValue());}catch(RuntimeException e){slots.release();throw e;}
            if(claim.lease()==null){slots.release();continue;}var lease=claim.lease();
            Runnable task=()->{active.put(lease,Thread.currentThread());try{work.execute(lease);}catch(Exception failed){jobs.retry(lease);}finally{try{consumer.completed(record.getStream(),record.getId().getValue(),lease);}finally{active.remove(lease);slots.release();}}};
            try{workers.execute(task);}catch(RejectedExecutionException stopped){slots.release();jobs.retry(lease);}
        }
    }
    public void heartbeat(){for(var entry:active.entrySet())try{if(!jobs.heartbeat(entry.getKey()))entry.getValue().interrupt();}catch(RuntimeException unavailable){LOG.warn("Index heartbeat deferred: SQL unavailable");}}
    public void stop(){running=false;poll.shutdown();maintenance.shutdown();heartbeats.shutdown();active.values().forEach(Thread::interrupt);workers.shutdownNow();}
    public boolean isRunning(){return running;}
}
