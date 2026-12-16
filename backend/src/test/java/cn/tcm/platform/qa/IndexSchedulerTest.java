package cn.tcm.platform.qa;

import cn.tcm.platform.qa.application.IndexJobs;
import cn.tcm.platform.qa.infrastructure.*;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.stream.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class IndexSchedulerTest {
    @Test void disabledFlagsAndMissingFormalWorkPreventAutomaticConsumption(){
        var commands=mock(org.springframework.data.redis.core.StringRedisTemplate.class);var blocking=mock(org.springframework.data.redis.core.StringRedisTemplate.class);
        var runner=new org.springframework.boot.test.context.runner.ApplicationContextRunner().withUserConfiguration(IndexWorkerConfiguration.class)
            .withBean(IndexJobs.class,()->mock(IndexJobs.class)).withBean(org.springframework.jdbc.core.JdbcTemplate.class,()->mock(org.springframework.jdbc.core.JdbcTemplate.class))
            .withBean(com.fasterxml.jackson.databind.ObjectMapper.class,com.fasterxml.jackson.databind.ObjectMapper::new)
            .withBean(IndexRedisProperties.class,()->new IndexRedisProperties(false,false,"synthetic",null,null))
            .withBean("streamCommandsRedisTemplate",org.springframework.data.redis.core.StringRedisTemplate.class,()->commands)
            .withBean("streamBlockingRedisTemplate",org.springframework.data.redis.core.StringRedisTemplate.class,()->blocking);
        runner.run(c->{assertThat(c).doesNotHaveBean(IndexStreamConsumer.class);assertThat(c).doesNotHaveBean(IndexScheduler.class);});
        runner.withPropertyValues("tcm.jobs.enabled=false","tcm.index.jobs-enabled=true").run(c->assertThat(c).doesNotHaveBean(IndexStreamConsumer.class));
        runner.withPropertyValues("tcm.jobs.enabled=true","tcm.index.jobs-enabled=true","tcm.index.config-hash="+"a".repeat(64)).run(c->{assertThat(c).hasNotFailed();assertThat(c).hasSingleBean(IndexStreamConsumer.class);assertThat(c).doesNotHaveBean(IndexScheduler.class);});
        verify(commands,never()).opsForStream();verify(blocking,never()).opsForStream();
    }
    @Test void blockedTransportAndSourceWorkCannotStarveIndexHeartbeatAndCapacityIsTwo()throws Exception {
        var jobs=mock(IndexJobs.class);var consumer=mock(IndexStreamConsumer.class);
        var release=new CountDownLatch(1);var entered=new CountDownLatch(2);var polled=new CountDownLatch(1);var sourceEntered=new CountDownLatch(1);
        var source=Executors.newSingleThreadExecutor();var count=new AtomicInteger();
        source.submit(()->{sourceEntered.countDown();try{release.await();}catch(InterruptedException e){Thread.currentThread().interrupt();}});
        assertThat(sourceEntered.await(2,TimeUnit.SECONDS)).isTrue();
        when(consumer.read(anyInt())).thenAnswer(invocation->{polled.countDown();return List.of(StreamRecords.newRecord().in("build").ofMap(Map.<Object,Object>of("payload","one")).withId(RecordId.of("1-0")),StreamRecords.newRecord().in("build").ofMap(Map.<Object,Object>of("payload","two")).withId(RecordId.of("2-0")));});
        when(consumer.accept(anyString(),anyString(),anyMap())).thenAnswer(i->{int n=count.incrementAndGet();return new IndexJobs.Claim(new IndexJobs.Lease(n,1,n,"synthetic",1,(long)n),false);});
        when(jobs.heartbeat(any())).thenReturn(true);
        var scheduler=new IndexScheduler(jobs,consumer,lease->{entered.countDown();release.await();});
        try{scheduler.start();assertThat(polled.await(3,TimeUnit.SECONDS)).isTrue();assertThat(entered.await(3,TimeUnit.SECONDS)).isTrue();
            scheduler.heartbeat();verify(jobs,times(2)).heartbeat(any());assertThat(count.get()).isEqualTo(2);verify(consumer,times(1)).read(2);
        }finally{release.countDown();scheduler.stop();source.shutdownNow();}
    }
    @Test void failedWorkPersistsRetryBeforeAttemptingAck()throws Exception {
        var jobs=mock(IndexJobs.class);var consumer=mock(IndexStreamConsumer.class);var acknowledged=new CountDownLatch(1);var lease=new IndexJobs.Lease(1,1,1,"synthetic",1,1L);
        when(consumer.read(anyInt())).thenReturn(List.of(StreamRecords.newRecord().in("build").ofMap(Map.<Object,Object>of()).withId(RecordId.of("1-0"))));
        when(consumer.accept(anyString(),anyString(),anyMap())).thenReturn(new IndexJobs.Claim(lease,false));
        doAnswer(i->{acknowledged.countDown();return null;}).when(consumer).completed(anyString(),anyString(),any());
        var scheduler=new IndexScheduler(jobs,consumer,l->{throw new IllegalStateException("synthetic private failure");});
        try{scheduler.start();assertThat(acknowledged.await(3,TimeUnit.SECONDS)).isTrue();var order=inOrder(jobs,consumer);order.verify(jobs).retry(lease);order.verify(consumer).completed("build","1-0",lease);}finally{scheduler.stop();}
    }
}
