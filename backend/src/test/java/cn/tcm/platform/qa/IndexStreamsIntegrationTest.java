package cn.tcm.platform.qa;

import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.qa.application.*;
import cn.tcm.platform.qa.infrastructure.*;
import com.fasterxml.jackson.databind.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.data.redis.connection.lettuce.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.connection.stream.*;
import org.springframework.data.domain.Range;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;

/** Real Redis + MySQL component tests; synthetic fixed snapshots, no claim of formal store execution. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@EnabledIfEnvironmentVariable(named="TCM_Q1_REDIS_TESTS",matches="1|true")
class IndexStreamsIntegrationTest {
    JdbcTemplate db;DataSourceTransactionManager manager;TransactionTemplate tx;ContentSupport c;IndexRepository ledger;IndexOutbox outbox;IndexDispatchRepository dispatch;IndexJobs jobs;IndexStreamConsumer consumer;
    ObjectMapper json=new ObjectMapper();String namespace,hash;long revision,generation,target,job;LettuceConnectionFactory factory,blockingFactory;StringRedisTemplate redis,blocking;
    io.lettuce.core.resource.ClientResources resources;
    @BeforeAll void setup()throws Exception {
        String schema=System.getenv("TCM_QA_TEST_SCHEMA"),url=System.getenv("SPRING_DATASOURCE_URL");
        if(schema==null||!schema.matches("qa_q0_[a-f0-9]{32}")||url==null||!url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/"+schema+"\\?.*"))throw new IllegalStateException("Use UUID wrapper");
        var ds=new DriverManagerDataSource(url,System.getenv("SPRING_DATASOURCE_USERNAME"),System.getenv("SPRING_DATASOURCE_PASSWORD"));db=new JdbcTemplate(ds);manager=new DataSourceTransactionManager(ds);tx=new TransactionTemplate(manager);c=new ContentSupport(db);ledger=new IndexRepository(db,manager,json);Flyway.configure().dataSource(ds).load().migrate();
        var env=new HashMap<String,String>();for(String line:Files.readAllLines(Path.of(System.getenv("TCM_Q1_REDIS_ENV_FILE"))))if(line.contains("=")){var pair=line.split("=",2);env.put(pair[0],pair[1]);}
        namespace=env.get("AI_INDEX_NAMESPACE");assertThat(namespace).matches("tcm-q1-redis-test-[a-f0-9]{12}");assertThat(namespace).isEqualTo(System.getenv("TCM_Q1_REDIS_PROJECT"));
        // Dispatch fault tests restart this owned container; Docker can assign a new ephemeral host port.
        var compose=Path.of(System.getenv("TCM_Q1_REDIS_COMPOSE")).toRealPath();assertThat(compose).startsWith(Path.of("../runtime").toRealPath());
        var lookup=new ProcessBuilder("docker","compose","-p",namespace,"-f",compose.toString(),"port","qa-redis-streams","6379").redirectErrorStream(true).start();
        assertThat(lookup.waitFor(10,TimeUnit.SECONDS)).isTrue();assertThat(lookup.exitValue()).isZero();
        String endpoint=new String(lookup.getInputStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).trim();assertThat(endpoint).matches("127\\.0\\.0\\.1:[0-9]+");env.put("INDEX_REDIS_STREAMS_PORT",endpoint.substring(endpoint.lastIndexOf(':')+1));
        resources=io.lettuce.core.resource.DefaultClientResources.builder().ioThreadPoolSize(2).computationThreadPoolSize(2).build();
        factory=connect(env,false);blockingFactory=connect(env,true);redis=new StringRedisTemplate(factory);blocking=new StringRedisTemplate(blockingFactory);
        var props=new IndexRedisProperties(false,false,namespace,null,null);outbox=new IndexOutbox(db,json,props);dispatch=new IndexDispatchRepository(db,manager,json,props);
        // Batching is pure for a fixed candidate; business eligibility is separately covered by snapshot/event suites.
        jobs=new IndexJobs(db,json,manager,props,new IndexManifestService(null,json,null,null),null);
    }
    private LettuceConnectionFactory connect(Map<String,String> env,boolean dedicated){
        var cfg=new org.springframework.data.redis.connection.RedisStandaloneConfiguration(env.get("INDEX_REDIS_STREAMS_HOST"),Integer.parseInt(env.get("INDEX_REDIS_STREAMS_PORT")));cfg.setUsername(env.get("INDEX_REDIS_STREAMS_USERNAME"));cfg.setPassword(env.get("INDEX_REDIS_STREAMS_PASSWORD"));
        var f=new LettuceConnectionFactory(cfg,LettuceClientConfiguration.builder().clientResources(resources).commandTimeout(Duration.ofSeconds(2)).shutdownTimeout(Duration.ofMillis(100)).build());f.setShareNativeConnection(!dedicated);f.afterPropertiesSet();f.start();return f;
    }
    @BeforeEach void fixture()throws Exception {
        String name="s_"+UUID.randomUUID().toString().replace("-","");long owner=c.insert("INSERT INTO sys_users(username,password_hash,nickname) VALUES(?,'unused','synthetic')",name);
        long resource=c.insert("INSERT INTO content_resources(resource_type,owner_id) VALUES('KNOWLEDGE',?)",owner);revision=c.insert("INSERT INTO content_revisions(resource_id,version_no,title,body,created_by) VALUES(?,1,'synthetic','synthetic',?)",resource,owner);
        var cfg=json.createObjectNode().put("contractVersion",2).put("namespace",namespace).put("providerCode","synthetic").put("embeddingModel","synthetic").put("embeddingDimensions",1024).put("embeddingDistance","cosine").put("chunkVersion","v2").put("factTemplateVersion","v2").put("graphProjectionVersion","v2");generation=ledger.createGeneration(name,cfg);hash=cn.tcm.platform.qa.domain.IndexManifest.hash(cfg);target=ledger.createTarget(generation,resource,revision);
        var wire=json.readTree(Files.readString(Path.of("../contracts/fixtures/qa-index-v2/wire.json"))).get(0).get("input");var manifest=json.createObjectNode();for(String key:List.of("chunks","nodes","facts"))manifest.set(key,wire.get(key));
        long snapshot=ledger.saveSnapshot(target,1,manifest,wire.path("chunks").size(),3,json.createObjectNode());ledger.bindSnapshot(target,1,snapshot);
        job=tx.execute(s->outbox.enqueueBuild("VECTOR_INDEX",target,1,Instant.now().minusSeconds(1)));
        consumer=new IndexStreamConsumer(redis,blocking,jobs,db,json,namespace,"streams_test",hash);consumer.initialize();
    }
    @AfterEach void cleanup(){if(consumer!=null){redis.delete(List.of(consumer.stream(false),consumer.stream(true)));tx.executeWithoutResult(s->{db.update("UPDATE async_job_attempts SET status='EXPIRED',finished_at=UTC_TIMESTAMP(3) WHERE job_id=? AND status='RUNNING'",job);db.update("UPDATE async_jobs SET status='CANCELLED',run_token=NULL,lease_until=NULL WHERE id=?",job);});}}
    @AfterAll void close(){if(factory!=null)factory.destroy();if(blockingFactory!=null)blockingFactory.destroy();if(resources!=null)resources.shutdown();}
    private IndexDispatchRepository.Publication publish(){var p=dispatch.claim("streams_test",hash);assertThat(p).isNotNull();assertThat(dispatch.sent(p,new IndexStreamPublisher(redis).publish(p))).isTrue();return p;}
    private List<MapRecord<String,Object,Object>> buildRead(){return blocking.opsForStream().read(Consumer.from(IndexStreamPublisher.GROUP,"first"),StreamReadOptions.empty().count(2),StreamOffset.create(consumer.stream(false),ReadOffset.lastConsumed()));}
    @Test void twoConnectionsRaceForOneSqlAttemptAndRetryCommitsBeforeAck()throws Exception {
        var p=publish();var m=json.readTree(p.message());var executor=Executors.newFixedThreadPool(2);var gate=new CountDownLatch(1);
        try{
            var first=executor.submit(()->{gate.await();return jobs.claim(m,"1-0","one",hash);});var second=executor.submit(()->{gate.await();return jobs.claim(m,"1-0","two",hash);});gate.countDown();
            var a=first.get(5,TimeUnit.SECONDS);var b=second.get(5,TimeUnit.SECONDS);assertThat(List.of(a,b).stream().filter(x->x.lease()!=null).count()).isEqualTo(1);
            var lease=a.lease()!=null?a.lease():b.lease();var record=buildRead().get(0);consumer.completed(record.getStream(),record.getId().getValue(),lease);assertThat(redis.opsForStream().pending(consumer.stream(false),IndexStreamPublisher.GROUP).getTotalPendingMessages()).isEqualTo(1);
            assertThat(jobs.retry(lease)).isTrue();
            tx.executeWithoutResult(s->assertThatThrownBy(()->consumer.completed(record.getStream(),record.getId().getValue(),lease)).isInstanceOf(IllegalStateException.class));
            assertThat(redis.opsForStream().pending(consumer.stream(false),IndexStreamPublisher.GROUP).getTotalPendingMessages()).isEqualTo(1);
            consumer.completed(record.getStream(),record.getId().getValue(),lease);assertThat(redis.opsForStream().pending(consumer.stream(false),IndexStreamPublisher.GROUP).getTotalPendingMessages()).isZero();assertThat(db.queryForObject("SELECT attempt_count FROM async_jobs WHERE id=?",Long.class,job)).isEqualTo(1);
        }finally{executor.shutdownNow();}
    }
    @Test void pelIdleDoesNotStealLiveSqlLeaseAndTerminalReplayOnlyRepairsAck(){
        publish();var record=buildRead().get(0);var claim=consumer.accept(record.getStream(),record.getId().getValue(),record.getValue());assertThat(claim.lease()).isNotNull();
        redis.execute((org.springframework.data.redis.core.RedisCallback<Object>)connection->connection.streamCommands().xClaim(consumer.stream(false).getBytes(java.nio.charset.StandardCharsets.UTF_8),IndexStreamPublisher.GROUP,"first",org.springframework.data.redis.connection.RedisStreamCommands.XClaimOptions.minIdle(Duration.ZERO).ids(record.getId()).idle(Duration.ofSeconds(121))));
        assertThat(jobs.heartbeat(claim.lease())).isTrue();var recovered=consumer.recover(false,2);assertThat(recovered).hasSize(1);assertThat(consumer.accept(record.getStream(),record.getId().getValue(),record.getValue()).lease()).isNull();
        assertThat(db.queryForObject("SELECT attempt_count FROM async_jobs WHERE id=?",Long.class,job)).isEqualTo(1);
        tx.executeWithoutResult(s->{db.update("UPDATE async_jobs SET status='SUCCEEDED',run_token=NULL,lease_until=NULL WHERE id=?",job);db.update("UPDATE async_job_attempts SET status='SUCCEEDED',finished_at=UTC_TIMESTAMP(3) WHERE id=?",claim.lease().attemptId());});
        assertThat(consumer.accept(record.getStream(),record.getId().getValue(),record.getValue()).acknowledge()).isTrue();assertThat(redis.opsForStream().pending(consumer.stream(false),IndexStreamPublisher.GROUP).getTotalPendingMessages()).isZero();
    }
    @Test void poisonIsDurablyHashedBeforeAckAndUnknownGroupStopsTrim(){
        var id=redis.opsForStream().add(consumer.stream(false),Map.of("payload","private-do-not-log"));var record=buildRead().get(0);
        assertThat(consumer.accept(record.getStream(),record.getId().getValue(),record.getValue()).acknowledge()).isTrue();
        assertThat(db.queryForObject("SELECT payload_hash FROM rag_index_message_failures WHERE namespace=? AND message_id=?",String.class,namespace,id.getValue())).isEqualTo(cn.tcm.platform.qa.domain.IndexManifest.textHash(record.getValue().toString()));
        redis.opsForStream().createGroup(consumer.stream(false),ReadOffset.from("0"),"unknown");assertThat(consumer.trim(false)).isEqualTo(-1);
    }
    @Test void lostStreamAndGroupAreRecreatedFromSqlWithoutNewAttempt(){
        publish();redis.delete(consumer.stream(false));consumer.initialize();db.update("UPDATE rag_index_dispatches SET published_at=UTC_TIMESTAMP(3)-INTERVAL 31 SECOND,next_publish_at=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND WHERE job_id=?",job);publish();
        var record=buildRead().get(0);assertThat(consumer.accept(record.getStream(),record.getId().getValue(),record.getValue()).lease().attemptNo()).isEqualTo(1);
    }
    @Test void trimPreservesOldPendingAndUnreadEntries(){
        String key=consumer.stream(false);
        for(int i=1;i<=300;i++)redis.opsForStream().add(StreamRecords.newRecord().in(key).ofMap(Map.of("payload","synthetic")).withId(RecordId.of("1-"+i)));
        var read=blocking.opsForStream().read(Consumer.from(IndexStreamPublisher.GROUP,"trim_test"),StreamReadOptions.empty().count(101),StreamOffset.create(key,ReadOffset.lastConsumed()));
        for(int i=0;i<100;i++)redis.opsForStream().acknowledge(key,IndexStreamPublisher.GROUP,read.get(i).getId());
        assertThat(consumer.trim(false)).isGreaterThanOrEqualTo(0);
        assertThat(redis.opsForStream().range(key,Range.closed("1-101","1-300"))).hasSize(200);
        assertThat(redis.opsForStream().pending(key,IndexStreamPublisher.GROUP).getTotalPendingMessages()).isEqualTo(1);
    }
    @Test void realSourceSchedulerAndRedisBlockingCannotStarveScheduledSqlHeartbeat()throws Exception {
        var sourceJobs=org.mockito.Mockito.mock(cn.tcm.platform.source.application.SourceJobs.class);
        var parser=org.mockito.Mockito.mock(cn.tcm.platform.source.infrastructure.SourceParser.class);
        var sourceLease=new cn.tcm.platform.source.domain.SourceProcessing.Lease(1,1,1,"synthetic");
        var sourceEntered=new CountDownLatch(1);var workEntered=new CountDownLatch(1);var heartbeat=new CountDownLatch(1);var release=new CountDownLatch(1);
        org.mockito.Mockito.when(sourceJobs.claim()).thenReturn(sourceLease);org.mockito.Mockito.when(sourceJobs.heartbeat(sourceLease)).thenReturn(true);
        org.mockito.Mockito.when(parser.process(sourceLease)).thenAnswer(i->{sourceEntered.countDown();release.await();return null;});
        var source=new cn.tcm.platform.source.infrastructure.SourceScheduler(sourceJobs,parser);var caller=Executors.newSingleThreadExecutor();
        var observed=org.mockito.Mockito.spy(jobs);
        org.mockito.Mockito.doAnswer(i->{boolean live=(boolean)i.callRealMethod();if(live)heartbeat.countDown();return live;}).when(observed).heartbeat(org.mockito.ArgumentMatchers.any());
        var scheduler=new IndexScheduler(observed,consumer,l->{workEntered.countDown();release.await();jobs.retry(l);});
        try{
            caller.submit(source::process);assertThat(sourceEntered.await(3,TimeUnit.SECONDS)).isTrue();publish();scheduler.start();
            assertThat(workEntered.await(20,TimeUnit.SECONDS)).isTrue();assertThat(heartbeat.await(25,TimeUnit.SECONDS)).isTrue();
            assertThat(sourceEntered.getCount()).isZero();assertThat(release.getCount()).isEqualTo(1);
            assertThat(db.queryForObject("SELECT TIMESTAMPDIFF(SECOND,UTC_TIMESTAMP(3),lease_until) FROM async_jobs WHERE id=?",Long.class,job)).isGreaterThan(60);
        }finally{release.countDown();scheduler.stop();source.stop();caller.shutdownNow();}
    }
    @Test void missingPelPayloadLeavesLiveLeaseAloneAndSqlExpiryRepairsIntent()throws Exception {
        publish();var record=buildRead().get(0);var old=consumer.accept(record.getStream(),record.getId().getValue(),record.getValue()).lease();
        redis.opsForStream().trim(consumer.stream(false),0);
        assertThat(consumer.recover(false,2)).isEmpty();assertThat(jobs.recover()).isZero();assertThat(jobs.live(job,old.runToken())).isTrue();
        db.update("UPDATE async_jobs SET lease_until=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND WHERE id=?",job);assertThat(jobs.recover()).isEqualTo(1);
        assertThat(jobs.live(job,old.runToken())).isFalse();
        db.update("UPDATE async_jobs SET available_at=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND WHERE id=?",job);db.update("UPDATE rag_index_dispatches SET next_publish_at=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND WHERE job_id=?",job);publish();
        var nextRecord=buildRead().get(0);var next=consumer.accept(nextRecord.getStream(),nextRecord.getId().getValue(),nextRecord.getValue()).lease();
        assertThat(next.attemptNo()).isEqualTo(2);assertThat(next.artifactId()).isNotEqualTo(old.artifactId());
    }
}
