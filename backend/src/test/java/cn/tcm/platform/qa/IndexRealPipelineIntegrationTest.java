package cn.tcm.platform.qa;

import cn.tcm.platform.qa.application.*;
import cn.tcm.platform.qa.infrastructure.*;
import cn.tcm.platform.qa.domain.IndexManifest;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.*;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.DEFINED_PORT,properties={"tcm.jobs.enabled=false","tcm.index.jobs-enabled=false"})
@EnabledIfEnvironmentVariable(named="TCM_Q1_REAL_MODELS",matches="1")
@EnabledIfEnvironmentVariable(named="TCM_Q1_STORE_TESTS",matches="1")
@EnabledIfEnvironmentVariable(named="TCM_Q1_REDIS_TESTS",matches="1")
@Transactional(propagation=Propagation.NOT_SUPPORTED)
class IndexRealPipelineIntegrationTest extends IndexBusinessFixture {
    @DynamicPropertySource static void configure(DynamicPropertyRegistry r){
        var env=System.getenv();
        if(!env.getOrDefault("TCM_Q1_TEST_NAMESPACE","").matches("q1test_[0-9a-f]{32}"))throw new IllegalStateException("Use isolated pipeline runner");
        r.add("server.port",()->env.get("Q1_BACKEND_PORT"));r.add("server.address",()->"127.0.0.1");
        r.add("tcm.ai.base-url",()->"http://127.0.0.1:"+env.get("Q1_AI_PORT"));
        r.add("tcm.ai.internal-token",()->env.get("Q1_TOKEN"));
        r.add("tcm.index.redis.namespace",()->env.get("TCM_Q1_TEST_NAMESPACE"));
        for(String kind:List.of("cache","streams")){
            String p="tcm.index.redis."+kind;
            r.add(p+"-enabled",()->"true");r.add(p+".host",()->"127.0.0.1");
            r.add(p+".port",()->env.get("Q1_"+kind.toUpperCase()+"_PORT"));r.add(p+".username",()->"default");
            r.add(p+".password",()->env.get("Q1_REDIS_PASS"));r.add(p+".ssl",()->"false");
        }
    }
    @Autowired RetrievalService retrieval;
    @Autowired IndexJobs jobs;
    @Autowired IndexGenerationService generations;
    @Autowired IndexWork work;
    @Autowired IndexReadFence fence;
    @Autowired IndexClient client;
    @Autowired IndexRedisProperties properties;
    @Autowired IndexDispatchRepository dispatch;
    @Autowired IndexSummaryCache cache;
    @Autowired @Qualifier("streamCommandsRedisTemplate") StringRedisTemplate commands;
    @Autowired @Qualifier("streamBlockingRedisTemplate") StringRedisTemplate blocking;
    @Autowired @Qualifier("cacheRedisTemplate") org.springframework.beans.factory.ObjectProvider<StringRedisTemplate> templates;
    private String docker(String... args)throws Exception{
        var command=new ArrayList<String>();command.add("docker");command.addAll(List.of(args));
        var builder=new ProcessBuilder(command);
        builder.environment().put("REDISCLI_AUTH",System.getenv("Q1_REDIS_PASS"));
        var process=builder.start();
        if(!process.waitFor(20,java.util.concurrent.TimeUnit.SECONDS)||process.exitValue()!=0)throw new IllegalStateException("Isolated Docker command failed");
        return new String(process.getInputStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).trim();
    }
    private String owned(String role)throws Exception{
        String run=properties.namespace().substring("q1test_".length());
        String id=docker("inspect","-f","{{.Id}}","q1-"+role+"-"+run);
        assertThat(id).matches("[a-f0-9]{64}");
        var labels=json.readTree(docker("inspect","-f","{{json .Config.Labels}}",id));
        assertThat(labels.path("tcm.q1.run").asText()).isEqualTo(run);
        return id;
    }
    private void cacheProof(long job,long artifact,String hash)throws Exception{
        var count=new java.util.concurrent.atomic.AtomicInteger();
        var measured=new org.springframework.jdbc.core.JdbcTemplate(db.getDataSource()){
            @Override public <T>T queryForObject(String sql,org.springframework.jdbc.core.RowMapper<T> mapper,Object...args){
                count.incrementAndGet();return super.queryForObject(sql,mapper,args);
            }
        };
        var left=new IndexSummaryCache(templates,properties,json,measured);
        var right=new IndexSummaryCache(templates,properties,json,measured);
        long version=scalar("SELECT state_version FROM async_jobs WHERE id=?",job);
        String prefix="q1:"+properties.namespace()+":cache:v1:job-progress:"+job+":";
        var redis=templates.getObject();var container=owned("cache");
        var summary=left.job(job,version,false);
        assertThat(right.job(job,version,false)).isEqualTo(summary);
        assertThat(count.get()).isOne();
        assertThat(redis.getExpire(prefix+version)).isBetween(0L,5L);
        // A separate redis-cli process fills a stale key after a newer SQL version is already cached.
        assertThat(docker("exec","-e","REDISCLI_AUTH",container,"redis-cli","SET",prefix+(version-1),"stale","EX","5")).isEqualTo("OK");
        assertThat(right.job(job,version,false)).isEqualTo(summary);
        assertThat(count.get()).isOne();
        redis.delete(prefix+version);
        assertThat(left.job(job,version,false).completed()).isPositive();
        assertThat(count.get()).isEqualTo(2);
        var off=new org.springframework.beans.factory.support.DefaultListableBeanFactory()
            .getBeanProvider(StringRedisTemplate.class);
        var uncached=new IndexSummaryCache(off,properties,json,measured);
        assertThat(uncached.job(job,version,false).completed()).isEqualTo(summary.completed());
        assertThat(count.get()).isEqualTo(3);
        assertThat(fence.canRead(artifact,hash)).isTrue();
        docker("pause",container);
        try{
            assertThat(right.job(job,version,false).completed()).isPositive();
            assertThat(right.metrics().get("fallback")).isPositive();
            assertThat(fence.canRead(artifact,hash)).isTrue();
        }finally{docker("unpause",container);}
    }
    private ObjectNode input(String action){
        return json.createObjectNode().put("requestKey",UUID.randomUUID().toString()).put("expectedHeadVersion",0).put("reason","synthetic "+action);
    }
    @Test void isolatedPublicationToActiveThenRevoke()throws Exception{
        var cfg=client.config();assertThat(cfg.path("embeddingModel").asText()).isEqualTo("text-embedding-v4");
        assertThat(cfg.path("embeddingDimensions").asInt()).isEqualTo(1024);
        String hash=IndexManifest.hash(cfg);
        db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,rp.role_id FROM sys_role_permissions rp JOIN sys_permissions p ON p.id=rp.permission_id WHERE p.code='system:job:manage' LIMIT 1",OWNER);
        var create=input("create").put("generation",properties.namespace());
        var created=generations.change(OWNER,"CREATE",0,create);
        assertThat(IndexManifest.canonical(generations.change(OWNER,"CREATE",0,create))).isEqualTo(IndexManifest.canonical(created));
        long gen=created.path("id").asLong();
        var tx=new TransactionTemplate(manager);
        publishWithIndependentReviewer();
        var relay=new IndexDispatchRelay(dispatch,new IndexStreamPublisher(commands),hash);
        var consumer=new IndexStreamConsumer(commands,blocking,jobs,db,json,properties.namespace(),"test_worker",hash);
        consumer.initialize();
        String queue=owned("streams");
        docker("pause",queue);
        try{
            assertThat(relay.tick()).isEqualTo(IndexDispatchRelay.Result.DEGRADED);
            assertThat(scalar("SELECT COUNT(*) FROM rag_index_dispatches WHERE state='WAITING'")).isEqualTo(2);
            assertThat(scalar("SELECT COUNT(*) FROM async_job_attempts t JOIN rag_index_dispatches d ON d.job_id=t.job_id")).isZero();
        }finally{docker("unpause",queue);}
        int sent=0;
        for(int i=0;i<40&&sent<2;i++){
            if(relay.tick()==IndexDispatchRelay.Result.SENT)sent++;
            else Thread.sleep(250);
        }
        assertThat(sent).isEqualTo(2);
        var artifacts=new ArrayList<Long>();
        for(int i=0;i<12&&artifacts.size()<2;i++){
            for(var message:consumer.read(2)){
                String stream=message.getStream(),mid=message.getId().getValue();
                var lease=consumer.accept(stream,mid,message.getValue()).lease();
                // A timed-out XADD may have reached Redis before the retry.
                if(lease==null)continue;
                assertThat(jobs.heartbeat(lease)).isTrue();
                work.execute(lease);
                assertThat(jobs.acknowledge(lease.jobId(),lease.dispatchVersion())).isTrue();
                consumer.completed(stream,mid,lease);
                artifacts.add(lease.artifactId());
                assertThat(fence.canRead(lease.artifactId(),hash)).isFalse();
            }
        }
        assertThat(artifacts).hasSize(2);
        assertThat(commands.opsForStream().pending(consumer.stream(false),IndexStreamPublisher.GROUP).getTotalPendingMessages()).isZero();
        var check=generations.change(OWNER,"CHECK",gen,input("check"));
        generations.check(gen);
        var detail=(ObjectNode)generations.detail(OWNER,gen);
        assertThat(detail.path("checkState").asText()).isEqualTo("PASSED");
        generations.detail(OWNER,gen);assertThat(cache.metrics().get("hit")).isPositive();
        var activate=input("activate").put("checkId",check.path("checkId").asText()).put("expectedManifestHash",detail.get("manifestHash").asText());
        db.update("INSERT INTO sys_users(id,username,password_hash,nickname) VALUES(81021,'q1_other_admin','unused','test')");
        db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT 81021,role_id FROM sys_user_roles WHERE user_id=?",OWNER);
        var start=new java.util.concurrent.CountDownLatch(1);
        var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
        try{
            var attempts=new ArrayList<java.util.concurrent.Future<Integer>>();
            for(long actor:List.of(OWNER,81021L))attempts.add(pool.submit(()->{
                start.await();
                try{
                    generations.change(actor,"ACTIVATE",gen,activate.deepCopy().put("requestKey",UUID.randomUUID().toString()));
                    return 200;
                }catch(cn.tcm.platform.common.ApiException rejected){return rejected.status;}
            }));
            start.countDown();
            assertThat(List.of(attempts.get(0).get(30,java.util.concurrent.TimeUnit.SECONDS),
                attempts.get(1).get(30,java.util.concurrent.TimeUnit.SECONDS))).containsExactlyInAnyOrder(200,409);
        }finally{pool.shutdownNow();}
        assertThat(scalar("SELECT lock_version FROM rag_index_head WHERE id=1")).isOne();
        db.update("INSERT IGNORE INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code='LEARNER'",OWNER);
        var found=retrieval.retrieve(OWNER,"固定别名",5);
        assertThat(found.unavailable()).isEmpty();
        assertThat(found.candidates()).hasSize(1);
        var answer=found.candidates().get(0);
        assertThat(answer.evidence().quoteText()).isEqualTo("合成测试");
        assertThat(answer.signals()).extracting(RetrievalService.Signal::channel)
            .containsExactlyInAnyOrder("STRUCTURED","VECTOR","GRAPH");
        assertThat(answer.signals()).anyMatch(s->"cosine_distance".equals(s.metricName())&&s.rawMetric()!=null);
        var rebuilding=generations.change(OWNER,"CREATE",0,input("rebuild").put("expectedHeadVersion",1)
            .put("generation",properties.namespace()+"_next")).path("id").asLong();
        generations.seed(rebuilding);
        assertThat(scalar("SELECT COUNT(*) FROM rag_index_targets WHERE generation_id=?",rebuilding)).isPositive();
        for(long id:artifacts)assertThat(fence.canRead(id,hash)).isTrue();
        cacheProof(scalar("SELECT job_id FROM rag_index_artifacts WHERE id=?",artifacts.get(0)),artifacts.get(0),hash);
        tx.executeWithoutResult(s->{db.update("UPDATE source_documents SET rag_use_allowed=0 WHERE id=?",DOCUMENT);events.documentChanged(DOCUMENT,"fixture-revoked");});
        for(long id:artifacts)assertThat(fence.canRead(id,hash)).isFalse();
        assertThat(retrieval.retrieve(OWNER,"固定别名",5).candidates()).isEmpty();
        for(int i=0;i<8;i++)if(relay.tick()==IndexDispatchRelay.Result.EMPTY)break;
        for(int i=0;i<12&&scalar("SELECT COUNT(*) FROM rag_index_artifacts WHERE status='DELETED'")<2;i++){
            for(var message:consumer.read(1)){
                var lease=consumer.accept(message.getStream(),message.getId().getValue(),message.getValue()).lease();
                if(lease!=null){work.execute(lease);consumer.completed(message.getStream(),message.getId().getValue(),lease);}
            }
        }
        assertThat(scalar("SELECT COUNT(*) FROM rag_index_artifacts WHERE status='DELETED'")).isEqualTo(2);
        for(boolean remove:List.of(false,true))
            assertThat(commands.opsForStream().pending(consumer.stream(remove),IndexStreamPublisher.GROUP)
                .getTotalPendingMessages()).isZero();
    }
}
