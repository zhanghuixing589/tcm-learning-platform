package cn.tcm.platform.qa;

import cn.tcm.platform.qa.infrastructure.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.connection.stream.*;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.mockito.Mockito;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="TCM_Q1_REDIS_TESTS",matches="1|true")
class IndexRedisConnectionsIntegrationTest {
    private ApplicationContextRunner runner(boolean wrongPassword) throws Exception {
        var values=new HashMap<String,String>();
        String fixture=System.getenv("TCM_Q1_REDIS_ENV_FILE");
        Path file=Path.of(fixture==null?"../runtime/index-redis.env":fixture).toRealPath();
        assertThat(file).startsWith(Path.of("../runtime").toRealPath());
        for(String line:Files.readAllLines(file)) if(line.contains("=")&&!line.startsWith("#")){
            var parts=line.split("=",2);values.put(parts[0],parts[1]);
        }
        if(fixture!=null){
            String project=System.getenv("TCM_Q1_REDIS_PROJECT");
            assertThat(project).matches("tcm-q1-redis-test-[a-f0-9]{12}").isEqualTo(values.get("AI_INDEX_NAMESPACE"));
            Path compose=Path.of(System.getenv("TCM_Q1_REDIS_COMPOSE")).toRealPath();
            assertThat(compose.getParent()).isEqualTo(file.getParent());
            // Restarting either fixture during fault injection can change the host port.
            for(String role:List.of("cache","streams")){
                var lookup=new ProcessBuilder("docker","compose","-p",project,"-f",compose.toString(),
                        "port","qa-redis-"+role,"6379").redirectErrorStream(true).start();
                assertThat(lookup.waitFor(20,TimeUnit.SECONDS)).isTrue();
                assertThat(lookup.exitValue()).isZero();
                String endpoint=new String(lookup.getInputStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).trim();
                assertThat(endpoint).matches("127[.]0[.]0[.]1:[0-9]+");
                String prefix="INDEX_REDIS_"+role.toUpperCase(Locale.ROOT);
                assertThat(values.get(prefix+"_HOST")).isEqualTo("127.0.0.1");
                values.put(prefix+"_PORT",endpoint.substring(endpoint.lastIndexOf(':')+1));
            }
        }
        var properties=new ArrayList<String>();
        properties.add("tcm.index.redis.cache-enabled=true");properties.add("tcm.index.redis.streams-enabled=true");
        properties.add("tcm.index.redis.namespace="+values.get("AI_INDEX_NAMESPACE"));
        for(String role:List.of("cache","streams"))for(String field:List.of("host","port","username","password","ssl")){
            String value=values.get("INDEX_REDIS_"+role.toUpperCase()+"_"+field.toUpperCase());
            if(wrongPassword&&field.equals("password"))value="intentionally-invalid-test-password";
            properties.add("tcm.index.redis."+role+"."+field+"="+value);
        }
        return new ApplicationContextRunner().withUserConfiguration(IndexRedisConfiguration.class).withPropertyValues(properties.toArray(String[]::new));
    }
    @Test void realAuthenticationCacheTtlStreamsAndAclIsolation() throws Exception {
        runner(false).run(c->{
            assertThat(c).hasNotFailed();var status=c.getBean(IndexRedisStatus.class).check();
            assertThat(status).containsEntry("cache","HEALTHY").containsEntry("streams","HEALTHY");
            var cache=c.getBean("cacheRedisTemplate",StringRedisTemplate.class);
            var streams=c.getBean("streamCommandsRedisTemplate",StringRedisTemplate.class);
            String id=UUID.randomUUID().toString(),prefix="q1:"+c.getBean(IndexRedisProperties.class).namespace();
            String key=prefix+":cache:batch1:"+id,stream=prefix+":stream:batch1:"+id;
            try {
                cache.opsForValue().set(key,"synthetic",Duration.ofSeconds(5));
                assertThat(cache.opsForValue().get(key)).isEqualTo("synthetic");assertThat(cache.getExpire(key)).isBetween(0L,5L);
                assertThatThrownBy(()->cache.opsForValue().get("q1:other:cache:private")).isInstanceOf(Exception.class);
                assertThatThrownBy(()->streams.opsForValue().set(prefix+":stream:forbidden:"+id,"x")).isInstanceOf(Exception.class);
                try(var connection=cache.getConnectionFactory().getConnection()) {
                    assertThatThrownBy(()->connection.serverCommands().getConfig("maxmemory-policy")).isInstanceOf(Exception.class);
                }
                var record=streams.opsForStream().add(stream,Map.of("kind","synthetic"));
                streams.opsForStream().createGroup(stream,ReadOffset.from("0"),"batch1");
                var rows=streams.opsForStream().read(Consumer.from("batch1","consumer1"),StreamReadOptions.empty().count(1),StreamOffset.create(stream,ReadOffset.lastConsumed()));
                assertThat(rows).hasSize(1);assertThat(rows.get(0).getId()).isEqualTo(record);
                assertThat(streams.opsForStream().pending(stream,"batch1").getTotalPendingMessages()).isEqualTo(1);
                assertThat(streams.opsForStream().acknowledge(stream,"batch1",record)).isEqualTo(1);
                assertThat(streams.opsForStream().pending(stream,"batch1").getTotalPendingMessages()).isZero();
            } finally {cache.delete(key);streams.delete(List.of(stream,prefix+":stream:forbidden:"+id));}
        });
    }
    @Test @SuppressWarnings("unchecked") void expiredEntryForcesReloadAndAnOldFillCannotReplaceANewVersion() throws Exception {
        runner(false).run(c->{
            var cache=c.getBean("cacheRedisTemplate",StringRedisTemplate.class);
            var props=c.getBean(IndexRedisProperties.class);
            var db=Mockito.mock(JdbcTemplate.class);
            long id=ThreadLocalRandom.current().nextLong(1,Long.MAX_VALUE);
            var old=new IndexSummaryCache.Summary("1",1,5,2,0,0);
            var current=new IndexSummaryCache.Summary("2",2,5,5,0,0);
            Mockito.when(db.queryForObject(Mockito.anyString(),
                Mockito.any(RowMapper.class),Mockito.eq(id)))
                .thenReturn(old,current,current);
            var json=new ObjectMapper();
            ObjectProvider<StringRedisTemplate> source=Mockito.mock(ObjectProvider.class);
            Mockito.when(source.getIfAvailable()).thenReturn(cache);
            var first=new IndexSummaryCache(source,props,json,db);
            var second=new IndexSummaryCache(source,props,json,db);
            String key="q1:"+props.namespace()+":cache:v1:job-progress:"+id+":";
            TransactionSynchronizationManager.initSynchronization();
            List<TransactionSynchronization> delayed;
            try{
                assertThat(first.job(id,1,false)).isEqualTo(old);
                delayed=TransactionSynchronizationManager.getSynchronizations();
            }finally{TransactionSynchronizationManager.clearSynchronization();}
            assertThat(second.job(id,2,false)).isEqualTo(current);
            delayed.forEach(TransactionSynchronization::afterCommit);
            assertThat(cache.opsForValue().get(key+"1")).isNotNull();
            assertThat(first.job(id,2,false)).isEqualTo(current);
            assertThat(first.metrics().get("hit")).isOne();
            assertThat(cache.getExpire(key+"2")).isBetween(1L,5L);
            Thread.sleep(5200);
            assertThat(cache.opsForValue().get(key+"2")).isNull();
            assertThat(first.job(id,2,false)).isEqualTo(current);
            Mockito.verify(db,Mockito.times(3)).queryForObject(Mockito.anyString(),
                Mockito.any(RowMapper.class),Mockito.eq(id));
        });
    }
    @Test void blockingStreamReadDoesNotBlockControlConnectionOrCache() throws Exception {
        runner(false).run(c->{
            var blocking=c.getBean("streamBlockingRedisTemplate",StringRedisTemplate.class);
            var factory=c.getBean("streamBlockingConnectionFactory",LettuceConnectionFactory.class);
            assertThat(factory.getShareNativeConnection()).isFalse();
            String key="q1:"+c.getBean(IndexRedisProperties.class).namespace()+":stream:batch1:"+UUID.randomUUID();
            var pool=Executors.newSingleThreadExecutor();var started=new CountDownLatch(1);
            var commands=c.getBean("streamCommandsRedisTemplate",StringRedisTemplate.class);
            try {
                commands.opsForStream().add(key,Map.of("kind","synthetic"));
                commands.opsForStream().createGroup(key,ReadOffset.latest(),"block");
                Future<?> wait=pool.submit(()->{started.countDown();return blocking.opsForStream().read(Consumer.from("block","consumer1"),StreamReadOptions.empty().count(1).block(Duration.ofSeconds(1)),StreamOffset.create(key,ReadOffset.lastConsumed()));});
                assertThat(started.await(1,TimeUnit.SECONDS)).isTrue();
                Thread.sleep(100);assertThat(wait.isDone()).isFalse();
                assertThat(c.getBean(IndexRedisStatus.class).check()).containsEntry("cache","HEALTHY").containsEntry("streams","HEALTHY");
                assertThat(wait.isDone()).isFalse();
                wait.get(3,TimeUnit.SECONDS);
            }finally {pool.shutdownNow();commands.delete(key);}
        });
    }
    @Test void wrongCredentialsAreBoundedAndReportedOnlyAsDegraded() throws Exception {
        runner(true).run(c->{assertThat(c).hasNotFailed();assertThat(c.getBean(IndexRedisStatus.class).check())
            .containsEntry("cache","DEGRADED").containsEntry("streams","DEGRADED");});
    }
}
