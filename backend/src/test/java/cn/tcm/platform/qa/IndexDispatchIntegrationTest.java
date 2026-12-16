package cn.tcm.platform.qa;

import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.qa.domain.*;
import cn.tcm.platform.qa.infrastructure.*;
import com.fasterxml.jackson.databind.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.transaction.support.*;
import org.springframework.data.redis.connection.*;
import org.springframework.data.redis.connection.lettuce.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.assertj.core.api.Assertions.*;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class IndexDispatchIntegrationTest {
    private JdbcTemplate db;private TransactionTemplate tx;private DataSourceTransactionManager manager;
    private final ObjectMapper json=new ObjectMapper();private ContentSupport c;private IndexRepository ledger;
    private IndexOutbox outbox;private IndexDispatchRepository dispatch;private String namespace,hash;
    private final Map<String,String> redisEnv=new HashMap<>();private String project,compose;
    private long user,resource,revision,generation,target;private final List<Long> generations=new ArrayList<>();
    private LettuceConnectionFactory factory,probeFactory;private StringRedisTemplate redis,probe;
    private final io.lettuce.core.resource.ClientResources resources=io.lettuce.core.resource.DefaultClientResources.builder().ioThreadPoolSize(2).computationThreadPoolSize(2).build();
    @AfterAll void releaseResources(){resources.shutdown();}
    private IndexRedisProperties properties(){return new IndexRedisProperties(false,false,namespace,null,null);}
    @BeforeAll void isolatedDatabase() throws Exception {
        String schema=System.getenv("TCM_QA_TEST_SCHEMA"),url=System.getenv("SPRING_DATASOURCE_URL");
        if(schema==null||!schema.matches("qa_q0_[a-f0-9]{32}")||url==null||!url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/"+schema+"\\?.*"))throw new IllegalStateException("Use the UUID isolation wrapper");
        var source=new DriverManagerDataSource(url,System.getenv("SPRING_DATASOURCE_USERNAME"),System.getenv("SPRING_DATASOURCE_PASSWORD"));
        db=new JdbcTemplate(source);manager=new DataSourceTransactionManager(source);tx=new TransactionTemplate(manager);c=new ContentSupport(db);ledger=new IndexRepository(db,manager,json);
        Flyway.configure().dataSource(source).load().migrate();
        String file=System.getenv("TCM_Q1_REDIS_ENV_FILE");
        if(file!=null){for(String line:Files.readAllLines(Path.of(file)))if(line.contains("=")){var p=line.split("=",2);redisEnv.put(p[0],p[1]);}
            namespace=redisEnv.get("AI_INDEX_NAMESPACE");project=System.getenv("TCM_Q1_REDIS_PROJECT");compose=System.getenv("TCM_Q1_REDIS_COMPOSE");
            assertThat(project).matches("tcm-q1-redis-test-[a-f0-9]{12}");assertThat(namespace).isEqualTo(project);
            assertThat(Path.of(compose).toRealPath()).startsWith(Path.of("../runtime").toRealPath());
        }else namespace="q1sql_"+UUID.randomUUID().toString().replace("-","");
        outbox=new IndexOutbox(db,json,properties());dispatch=new IndexDispatchRepository(db,manager,json,properties());
    }
    @BeforeEach void fixture() throws Exception {
        String name="q1_"+UUID.randomUUID().toString().replace("-","");
        user=c.insert("INSERT INTO sys_users(username,password_hash,nickname) VALUES(?,'unused','synthetic')",name);
        resource=c.insert("INSERT INTO content_resources(resource_type,owner_id) VALUES('KNOWLEDGE',?)",user);
        revision=c.insert("INSERT INTO content_revisions(resource_id,version_no,title,body,created_by) VALUES(?,1,'synthetic','synthetic',?)",resource,user);
        generation=newGeneration(name);target=ledger.createTarget(generation,resource,revision);
        hash=db.queryForObject("SELECT config_hash FROM rag_index_generations WHERE id=?",String.class,generation);
        if(!redisEnv.isEmpty())connectRedis();
    }
    private long newGeneration(String name)throws Exception {
        var cfg=json.readTree("{\"contractVersion\":2,\"namespace\":\""+namespace+"\",\"providerCode\":\"synthetic\",\"embeddingModel\":\"synthetic\",\"embeddingDimensions\":1024,\"embeddingDistance\":\"cosine\",\"chunkVersion\":\"v2\",\"factTemplateVersion\":\"v2\",\"graphProjectionVersion\":\"v2\"}");
        long id=ledger.createGeneration(name,cfg);generations.add(id);return id;
    }
    private long enqueue(String type){return tx.execute(s->outbox.enqueueBuild(type,target,1,Instant.now().minusSeconds(1)));}
    private long scalar(String sql,Object...args){return Objects.requireNonNull(db.queryForObject(sql,Long.class,args));}
    private void due(long job){db.update("UPDATE rag_index_dispatches SET next_publish_at=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND WHERE job_id=?",job);}
    private void expired(long job){db.update("UPDATE rag_index_dispatches SET lease_until=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND WHERE job_id=? AND state='PUBLISHING'",job);}
    private IndexDispatchRelay relay(IndexDispatchRelay.Publisher publisher){return new IndexDispatchRelay(dispatch,publisher,hash);}
    private String stream(){return "q1:"+namespace+":stream:build:v1";}
    @AfterEach void cleanup(){
        if(redis!=null){try{redis.delete(List.of(stream(),"q1:"+namespace+":stream:remove:v1"));}finally{factory.destroy();probeFactory.destroy();redis=null;}}
        // Only records linked to this test's generated generations/user, inside the guarded UUID DB.
        for(long g:generations){
            db.update("UPDATE rag_index_targets SET state='DIRTY',desired_snapshot_id=NULL,vector_artifact_id=NULL,graph_artifact_id=NULL WHERE generation_id=?",g);
            db.update("DELETE b FROM rag_index_batches b JOIN rag_index_artifacts a ON a.id=b.artifact_id WHERE a.generation_id=?",g);
            db.update("DELETE x FROM rag_index_cleanup_items x JOIN rag_index_artifacts a ON a.id=x.artifact_id WHERE a.generation_id=?",g);
            db.update("DELETE FROM rag_index_artifacts WHERE generation_id=?",g);
            db.update("DELETE d FROM rag_index_dependencies d JOIN rag_index_snapshots s ON s.id=d.snapshot_id JOIN rag_index_targets t ON t.id=s.target_id WHERE t.generation_id=?",g);
            db.update("DELETE s FROM rag_index_snapshots s JOIN rag_index_targets t ON t.id=s.target_id WHERE t.generation_id=?",g);
            db.update("DELETE FROM rag_index_targets WHERE generation_id=?",g);
            db.update("DELETE d FROM rag_index_dispatches d JOIN async_jobs j ON j.id=d.job_id WHERE JSON_UNQUOTE(JSON_EXTRACT(j.payload,'$.generationId'))=?",Long.toString(g));
            db.update("DELETE a FROM async_job_attempts a JOIN async_jobs j ON j.id=a.job_id WHERE JSON_UNQUOTE(JSON_EXTRACT(j.payload,'$.generationId'))=?",Long.toString(g));
            db.update("DELETE FROM async_jobs WHERE JSON_UNQUOTE(JSON_EXTRACT(payload,'$.generationId'))=?",Long.toString(g));
            db.update("DELETE FROM rag_index_generations WHERE id=?",g);
        }
        generations.clear();db.update("DELETE FROM async_jobs WHERE revision_id=?",revision);db.update("DELETE FROM content_revisions WHERE id=?",revision);db.update("DELETE FROM content_resources WHERE id=?",resource);db.update("DELETE FROM sys_users WHERE id=?",user);
    }
    @Test void rollbackIsInvisibleAndRequiresCallerTransaction() throws Exception {
        var calls=new AtomicInteger();var r=relay(p->{calls.incrementAndGet();return "1-0";});
        assertThatThrownBy(()->outbox.enqueueBuild("VECTOR_INDEX",target,1,Instant.now())).isInstanceOf(IllegalStateException.class);
        tx.executeWithoutResult(s->{outbox.enqueueBuild("VECTOR_INDEX",target,1,Instant.now().minusSeconds(1));
            try{assertThat(CompletableFuture.supplyAsync(r::tick).get(3,TimeUnit.SECONDS)).isEqualTo(IndexDispatchRelay.Result.EMPTY);}catch(Exception e){throw new AssertionError(e);}s.setRollbackOnly();});
        assertThat(calls.get()).isZero();assertThat(scalar("SELECT COUNT(*) FROM async_jobs WHERE revision_id=?",revision)).isZero();
        assertThatThrownBy(()->tx.executeWithoutResult(s->r.tick())).isInstanceOf(IllegalStateException.class);
    }
    @Test void idempotencyAndEligibilityDoNotResetDeadlineAttemptsOrOldJobs(){
        long job=enqueue("VECTOR_INDEX");assertThat(enqueue("VECTOR_INDEX")).isEqualTo(job);
        assertThat(dispatch.claim("one","0".repeat(64))).isNull();
        db.update("UPDATE async_jobs SET available_at=UTC_TIMESTAMP(3)+INTERVAL 1 DAY WHERE id=?",job);assertThat(dispatch.claim("one",hash)).isNull();
        db.update("UPDATE async_jobs SET available_at=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND WHERE id=?",job);
        db.update("UPDATE rag_index_generations SET status='RETIRED' WHERE id=?",generation);assertThat(dispatch.claim("one",hash)).isNull();
        db.update("UPDATE rag_index_generations SET status='BUILDING' WHERE id=?",generation);
        assertThat(new IndexDispatchRepository(db,manager,json,new IndexRedisProperties(false,false,"foreign",null,null)).claim("one",hash)).isNull();
        db.update("UPDATE rag_index_targets SET target_epoch=2 WHERE id=?",target);assertThat(dispatch.claim("one",hash)).isNull();
        long newer=tx.execute(s->outbox.enqueueBuild("VECTOR_INDEX",target,2,Instant.now().minusSeconds(1)));assertThat(newer).isNotEqualTo(job);assertThat(dispatch.claim("one",hash).jobId()).isEqualTo(newer);
        c.insert("INSERT INTO async_jobs(job_type,idempotency_key,revision_id) VALUES('GRAPH_SYNC',?,?)","legacy_"+UUID.randomUUID(),revision);
        assertThat(dispatch.claim("two",hash)).isNull();
        assertThat(scalar("SELECT SUM(attempt_count) FROM async_jobs WHERE revision_id=?",revision)).isZero();
    }
    @Test void missingSlotIsRepairedWithoutRepublishingTerminalOrLiveRunningJob(){
        long job=enqueue("GRAPH_SYNC");db.update("DELETE FROM rag_index_dispatches WHERE job_id=?",job);
        var lease=dispatch.claim("one",hash);assertThat(lease).isNotNull();assertThat(dispatch.sent(lease,"1-0")).isTrue();
        db.update("UPDATE async_jobs SET status='RUNNING',lease_until=UTC_TIMESTAMP(3)+INTERVAL 90 SECOND WHERE id=?",job);
        assertThat(dispatch.claim("two",hash)).isNull();
        tx.executeWithoutResult(s->{db.update("UPDATE async_jobs SET status='SUCCEEDED',state_version=state_version+1 WHERE id=?",job);assertThat(dispatch.handled(job,lease.version())).isTrue();});
        assertThat(dispatch.sent(lease,"2-0")).isFalse();assertThat(dispatch.claim("two",hash)).isNull();
        assertThat(enqueue("GRAPH_SYNC")).isEqualTo(job);assertThat(db.queryForObject("SELECT state FROM rag_index_dispatches WHERE job_id=?",String.class,job)).isEqualTo("HANDLED");
        Instant when=Instant.now().minusSeconds(1).truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
        tx.executeWithoutResult(s->{db.update("UPDATE async_jobs SET status='RETRY_WAIT',available_at=?,state_version=state_version+1 WHERE id=?",java.sql.Timestamp.from(when),job);assertThat(dispatch.reschedule(job,lease.version(),when)).isTrue();});
        db.update("DELETE FROM rag_index_dispatches WHERE job_id=?",job);assertThat(dispatch.claim("retry",hash).version()).isGreaterThan(lease.version());
    }
    @Test void publicationFailureBackoffAndLeaseExpiryNeverConsumeAttempt(){
        long job=enqueue("VECTOR_INDEX");var lease=dispatch.claim("one",hash);assertThat(dispatch.claim("two",hash)).isNull();
        assertThat(dispatch.failed(lease)).isTrue();assertThat(dispatch.claim("two",hash)).isNull();due(job);
        var next=dispatch.claim("two",hash);expired(job);var recovered=dispatch.claim("three",hash);
        assertThat(recovered.version()).isEqualTo(lease.version());assertThat(dispatch.sent(next,"1-0")).isFalse();assertThat(dispatch.sent(recovered,"2-0")).isTrue();
        assertThat(scalar("SELECT attempt_count FROM async_jobs WHERE id=?",job)).isZero();assertThat(scalar("SELECT publish_failures FROM rag_index_dispatches WHERE job_id=?",job)).isEqualTo(1);
        db.update("UPDATE rag_index_dispatches SET published_at=UTC_TIMESTAMP(3)-INTERVAL 31 SECOND,next_publish_at=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND,publish_failures=8 WHERE job_id=?",job);
        assertThat(dispatch.failed(dispatch.claim("four",hash))).isTrue();assertThat(scalar("SELECT TIMESTAMPDIFF(SECOND,UTC_TIMESTAMP(3),next_publish_at) FROM rag_index_dispatches WHERE job_id=?",job)).isBetween(29L,30L);
    }
    @Test void newerNotificationVersionRejectsLateReceipt() {
        long job=enqueue("VECTOR_INDEX");var old=dispatch.claim("one",hash);Instant when=Instant.now().plusSeconds(300).truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
        tx.executeWithoutResult(s->{db.update("UPDATE async_jobs SET status='RETRY_WAIT',available_at=?,state_version=state_version+1 WHERE id=?",java.sql.Timestamp.from(when),job);assertThat(dispatch.reschedule(job,old.version(),when)).isTrue();});
        assertThat(dispatch.sent(old,"1-0")).isFalse();assertThat(dispatch.failed(old)).isFalse();assertThat(dispatch.claim("two",hash)).isNull();
        assertThat(scalar("SELECT dispatch_version FROM rag_index_dispatches WHERE job_id=?",job)).isEqualTo(2);
    }
    @Test void twoRelaysCannotOwnSamePublication()throws Exception {
        enqueue("VECTOR_INDEX");var start=new CountDownLatch(1);var pool=Executors.newFixedThreadPool(2);
        try{var a=pool.submit(()->{start.await();return dispatch.claim("one",hash);});var b=pool.submit(()->{start.await();return dispatch.claim("two",hash);});start.countDown();
            assertThat(java.util.stream.Stream.of(a.get(5,TimeUnit.SECONDS),b.get(5,TimeUnit.SECONDS)).filter(Objects::nonNull).count()).isEqualTo(1);
        }finally{pool.shutdownNow();}
    }
    @Test void snapshotPointersBatchReceiptsAndCleanupAreFenced()throws Exception {
        var manifest=json.readTree("{\"chunks\":[],\"facts\":[],\"nodes\":[]}");long snapshot=ledger.saveSnapshot(target,1,manifest,0,0,json.createObjectNode());ledger.bindSnapshot(target,1,snapshot);
        long other=newGeneration("q1_other_"+UUID.randomUUID());long otherTarget=ledger.createTarget(other,resource,revision);long foreign=ledger.saveSnapshot(otherTarget,1,manifest,0,0,json.createObjectNode());
        assertThatThrownBy(()->ledger.bindSnapshot(target,1,foreign)).isInstanceOf(IllegalArgumentException.class);
        long job=enqueue("VECTOR_INDEX");long attempt=c.insert("INSERT INTO async_job_attempts(job_id,attempt_no,run_token,started_at,status) VALUES(?,1,?,UTC_TIMESTAMP(3),'RUNNING')",job,UUID.randomUUID().toString());
        long artifact=c.insert("INSERT INTO rag_index_artifacts(generation_id,job_id,attempt_id,revision_id,channel,snapshot_id,content_hash,fact_hash,expected_count,storage_key) SELECT ?,?,?,?,'VECTOR',id,content_hash,fact_hash,0,? FROM rag_index_snapshots WHERE id=?",generation,job,attempt,revision,"owned_"+UUID.randomUUID(),snapshot);
        ledger.registerBatch(artifact,1,1,"a".repeat(64));ledger.registerBatch(artifact,1,1,"a".repeat(64));
        assertThatThrownBy(()->ledger.registerBatch(artifact,1,1,"b".repeat(64))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->ledger.registerBatch(artifact,2,2,"b".repeat(64))).isInstanceOf(IllegalArgumentException.class);
        ledger.verifyBatch(artifact,1,"a".repeat(64),0,"d".repeat(64));ledger.verifyBatch(artifact,1,"a".repeat(64),0,"d".repeat(64));
        assertThatThrownBy(()->ledger.verifyBatch(artifact,1,"a".repeat(64),1,"d".repeat(64))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->ledger.pointArtifacts(target,1,snapshot,artifact,artifact)).isInstanceOf(IllegalArgumentException.class);
        ledger.addDependency(snapshot,"RESOURCE",resource,null,json.createObjectNode());assertThatThrownBy(()->ledger.addDependency(snapshot,"RESOURCE",resource,null,json.createObjectNode())).isInstanceOf(org.springframework.dao.DuplicateKeyException.class);
        long remove=tx.execute(s->outbox.enqueueRemoval(generation,"synthetic",0,Instant.now()));
        assertThatThrownBy(()->ledger.freezeCleanup(remove,List.of(artifact))).isInstanceOf(IllegalArgumentException.class);
        long graphJob=enqueue("GRAPH_SYNC");long graphAttempt=c.insert("INSERT INTO async_job_attempts(job_id,attempt_no,run_token,started_at,status) VALUES(?,1,?,UTC_TIMESTAMP(3),'RUNNING')",graphJob,UUID.randomUUID().toString());
        long graphArtifact=c.insert("INSERT INTO rag_index_artifacts(generation_id,job_id,attempt_id,revision_id,channel,snapshot_id,content_hash,fact_hash,expected_count,storage_key,status) SELECT ?,?,?,?,'GRAPH',id,content_hash,fact_hash,0,?,'READY' FROM rag_index_snapshots WHERE id=?",generation,graphJob,graphAttempt,revision,"owned_"+UUID.randomUUID(),snapshot);
        db.update("UPDATE rag_index_artifacts SET status='READY' WHERE id=?",artifact);
        ledger.pointArtifacts(target,1,snapshot,artifact,graphArtifact);assertThat(db.queryForObject("SELECT state FROM rag_index_targets WHERE id=?",String.class,target)).isEqualTo("READY");
        assertThatThrownBy(()->ledger.pointArtifacts(target,1,snapshot,graphArtifact,artifact)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->ledger.freezeCleanup(remove,List.of(artifact))).isInstanceOf(IllegalArgumentException.class);
        db.update("UPDATE rag_index_targets SET state='DIRTY',vector_artifact_id=NULL,graph_artifact_id=NULL WHERE id=?",target);db.update("UPDATE rag_index_artifacts SET status='DELETE_PENDING' WHERE id=?",artifact);
        ledger.freezeCleanup(remove,List.of(artifact));ledger.freezeCleanup(remove,List.of(artifact));
        assertThatThrownBy(()->ledger.freezeCleanup(remove,List.of(artifact,graphArtifact))).isInstanceOf(IllegalArgumentException.class);
        db.update("UPDATE rag_index_artifacts SET status='READY' WHERE id=?",artifact);assertThatThrownBy(()->ledger.pointArtifacts(target,1,snapshot,artifact,graphArtifact)).isInstanceOf(IllegalArgumentException.class);
    }
    private String docker(String... command)throws Exception {
        if(project==null||!project.matches("tcm-q1-redis-test-[a-f0-9]{12}"))throw new IllegalStateException("Owned test project required");
        var args=new ArrayList<>(List.of("docker","compose","-p",project,"-f",compose));args.addAll(List.of(command));var process=new ProcessBuilder(args).redirectErrorStream(true).start();
        if(!process.waitFor(30,TimeUnit.SECONDS)){process.destroyForcibly();throw new IllegalStateException("Test container control timeout");}byte[] bytes=process.getInputStream().readAllBytes();assertThat(process.exitValue()).isZero();return new String(bytes,java.nio.charset.StandardCharsets.UTF_8).trim();
    }
    private void connectRedis()throws Exception {
        if(factory!=null){factory.destroy();probeFactory.destroy();}
        int port=Integer.parseInt(docker("port","qa-redis-streams","6379").replaceAll(".*:",""));
        factory=connection(port,redisEnv.get("INDEX_REDIS_STREAMS_USERNAME"),redisEnv.get("INDEX_REDIS_STREAMS_PASSWORD"));redis=new StringRedisTemplate(factory);
        probeFactory=connection(port,"index_probe",redisEnv.get("INDEX_REDIS_STREAMS_PROBE_PASSWORD"));probe=new StringRedisTemplate(probeFactory);
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(30);
        while(true){try(var connection=factory.getConnection()){if("PONG".equals(connection.ping()))break;}catch(RuntimeException unavailable){if(System.nanoTime()>deadline)throw new AssertionError("Owned Redis readiness timeout");Thread.sleep(100);}}
    }
    private LettuceConnectionFactory connection(int port,String name,String password){
        var config=new RedisStandaloneConfiguration("127.0.0.1",port);config.setUsername(name);config.setPassword(RedisPassword.of(password));
        var client=LettuceClientConfiguration.builder().clientResources(resources).commandTimeout(Duration.ofSeconds(2)).shutdownTimeout(Duration.ofMillis(100)).build();
        var result=new LettuceConnectionFactory(config,client);result.afterPropertiesSet();return result;
    }
    @Test @EnabledIfEnvironmentVariable(named="TCM_Q1_REDIS_TESTS",matches="1") void realRedisPublicationIsReadableFromGroupZeroAndCarriesOnlyReferences()throws Exception {
        long build=enqueue("VECTOR_INDEX");tx.executeWithoutResult(s->outbox.enqueueRemoval(generation,"remove",0,Instant.now().minusSeconds(1)));
        redis.opsForStream().add(stream(),Map.of("historical","synthetic"));
        var r=relay(new IndexStreamPublisher(redis));assertThat(r.tick()).isEqualTo(IndexDispatchRelay.Result.SENT);assertThat(r.tick()).isEqualTo(IndexDispatchRelay.Result.SENT);
        var records=redis.opsForStream().read(org.springframework.data.redis.connection.stream.Consumer.from(IndexStreamPublisher.GROUP,"synthetic"),org.springframework.data.redis.connection.stream.StreamReadOptions.empty().count(2),org.springframework.data.redis.connection.stream.StreamOffset.create(stream(),org.springframework.data.redis.connection.stream.ReadOffset.lastConsumed()));
        assertThat(records).hasSize(2);assertThat(records.get(0).getValue().get("historical")).isEqualTo("synthetic");var message=json.readTree(records.get(1).getValue().get("payload").toString());IndexExecutionContracts.message(message);
        assertThat(message.path("jobId").asText()).isEqualTo(Long.toString(build));assertThat(message.toString()).doesNotContain("runToken","password","quoteText");
        assertThat(scalar("SELECT attempt_count FROM async_jobs WHERE id=?",build)).isZero();assertThat(redis.opsForStream().size("q1:"+namespace+":stream:remove:v1")).isEqualTo(1);
    }
    @Test @EnabledIfEnvironmentVariable(named="TCM_Q1_REDIS_TESTS",matches="1") void realXaddCrashBeforeSqlReceiptAndLostStreamRecoverBySql(){
        long job=enqueue("GRAPH_SYNC");var publisher=new IndexStreamPublisher(redis);
        assertThatThrownBy(()->relay(p->{publisher.publish(p);throw new AssertionError("Synthetic process interruption");}).tick()).isInstanceOf(AssertionError.class);
        assertThat(redis.opsForStream().size(stream())).isEqualTo(1);expired(job);assertThat(relay(publisher).tick()).isEqualTo(IndexDispatchRelay.Result.SENT);
        assertThat(redis.opsForStream().size(stream())).isEqualTo(2);redis.delete(stream());
        db.update("UPDATE rag_index_dispatches SET published_at=UTC_TIMESTAMP(3)-INTERVAL 31 SECOND,next_publish_at=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND WHERE job_id=?",job);
        assertThat(relay(publisher).tick()).isEqualTo(IndexDispatchRelay.Result.SENT);assertThat(redis.opsForStream().size(stream())).isEqualTo(1);
        assertThat(scalar("SELECT attempt_count FROM async_jobs WHERE id=?",job)).isZero();
    }
    @Test @EnabledIfEnvironmentVariable(named="TCM_Q1_REDIS_TESTS",matches="1") void realRedisOutageAndAuthenticationFailureKeepSqlIntent()throws Exception {
        long job=enqueue("VECTOR_INDEX");var publisher=new IndexStreamPublisher(redis);
        docker("stop","qa-redis-streams");
        try{assertThat(relay(publisher).tick()).isEqualTo(IndexDispatchRelay.Result.DEGRADED);assertThat(scalar("SELECT publish_failures FROM rag_index_dispatches WHERE job_id=?",job)).isEqualTo(1);}
        finally{docker("start","qa-redis-streams");connectRedis();}
        var bad=connection(Integer.parseInt(docker("port","qa-redis-streams","6379").replaceAll(".*:","")),redisEnv.get("INDEX_REDIS_STREAMS_USERNAME"),"synthetic-invalid-password");
        try{due(job);assertThat(relay(new IndexStreamPublisher(new StringRedisTemplate(bad))).tick()).isEqualTo(IndexDispatchRelay.Result.DEGRADED);}finally{bad.destroy();}
        due(job);assertThat(relay(new IndexStreamPublisher(redis)).tick()).isEqualTo(IndexDispatchRelay.Result.SENT);assertThat(scalar("SELECT attempt_count FROM async_jobs WHERE id=?",job)).isZero();
    }
    @Test @EnabledIfEnvironmentVariable(named="TCM_Q1_REDIS_TESTS",matches="1") void realNoevictionOomBacksOffAndRecoversWithoutLosingIntent(){
        long job=enqueue("VECTOR_INDEX");String pressure="q1:"+namespace+":stream:pressure:"+UUID.randomUUID();boolean full=false;
        try(var control=probe.getConnectionFactory().getConnection()){
            assertThat(control.serverCommands().getConfig("maxmemory-policy").getProperty("maxmemory-policy")).isEqualTo("noeviction");
            // A large failed XADD can leave room for a tiny notification. Force the
            // private fixture below its existing usage so every new write is denied.
            control.serverCommands().setConfig("maxmemory","1");
            try{redis.opsForStream().add(pressure,Map.of("synthetic","x"));}catch(RuntimeException expected){for(Throwable cause=expected;cause!=null;cause=cause.getCause())if(cause.getMessage()!=null&&cause.getMessage().contains("OOM"))full=true;}
            assertThat(full).isTrue();assertThat(relay(new IndexStreamPublisher(redis)).tick()).isEqualTo(IndexDispatchRelay.Result.DEGRADED);
            assertThat(scalar("SELECT attempt_count FROM async_jobs WHERE id=?",job)).isZero();
            control.serverCommands().setConfig("maxmemory","128mb");redis.delete(pressure);due(job);
            assertThat(relay(new IndexStreamPublisher(redis)).tick()).isEqualTo(IndexDispatchRelay.Result.SENT);
        }finally{try(var control=probe.getConnectionFactory().getConnection()){control.serverCommands().setConfig("maxmemory","128mb");}redis.delete(pressure);}
    }
    @Test @EnabledIfEnvironmentVariable(named="TCM_Q1_REDIS_TESTS",matches="1") void realCacheEvictionCannotRemoveQueuedStream()throws Exception {
        enqueue("VECTOR_INDEX");assertThat(relay(new IndexStreamPublisher(redis)).tick()).isEqualTo(IndexDispatchRelay.Result.SENT);
        int port=Integer.parseInt(docker("port","qa-redis-cache","6379").replaceAll(".*:",""));
        var cacheFactory=connection(port,redisEnv.get("INDEX_REDIS_CACHE_USERNAME"),redisEnv.get("INDEX_REDIS_CACHE_PASSWORD"));
        var cacheProbeFactory=connection(port,"index_probe",redisEnv.get("INDEX_REDIS_CACHE_PROBE_PASSWORD"));
        var cache=new StringRedisTemplate(cacheFactory);var keys=new ArrayList<String>();
        try(var control=cacheProbeFactory.getConnection()){
            assertThat(control.serverCommands().getConfig("maxmemory-policy").getProperty("maxmemory-policy")).isEqualTo("allkeys-lru");
            control.serverCommands().setConfig("maxmemory","2mb");
            for(int i=0;i<100;i++){String key="q1:"+namespace+":cache:pressure:"+i;keys.add(key);cache.opsForValue().set(key,"x".repeat(32768));}
            assertThat(Long.parseLong(control.serverCommands().info("stats").getProperty("evicted_keys"))).isGreaterThan(0);
            assertThat(redis.opsForStream().size(stream())).isEqualTo(1);
        }finally{
            try(var control=cacheProbeFactory.getConnection()){control.serverCommands().setConfig("maxmemory","64mb");cache.delete(keys);}
            finally{cacheFactory.destroy();cacheProbeFactory.destroy();}
        }
    }
}
