package cn.tcm.platform.qa.infrastructure;

import cn.tcm.platform.qa.application.IndexJobs;
import cn.tcm.platform.qa.domain.*;
import com.fasterxml.jackson.databind.*;
import org.springframework.data.redis.connection.stream.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.jdbc.core.JdbcTemplate;
import java.time.Duration;
import java.util.*;
import java.nio.charset.StandardCharsets;

/** Bounded transport adapter. SQL determines whether any message may be acknowledged. */
public final class IndexStreamConsumer {
    private final StringRedisTemplate commands,blocking;private final IndexJobs jobs;private final JdbcTemplate db;private final ObjectMapper json;
    private final String namespace,consumer,configHash;private int turn;private final Map<String,String> cursors=new HashMap<>();
    private static final DefaultRedisScript<List> CLAIM=new DefaultRedisScript<>("return redis.call('XAUTOCLAIM',KEYS[1],ARGV[1],ARGV[2],120000,ARGV[3],'COUNT',ARGV[4])",List.class);
    private static final DefaultRedisScript<Long> TRIM=new DefaultRedisScript<>();
    static {TRIM.setLocation(new org.springframework.core.io.ClassPathResource("redis/trim-index-stream.lua"));TRIM.setResultType(Long.class);}
    public IndexStreamConsumer(StringRedisTemplate commands,StringRedisTemplate blocking,IndexJobs jobs,JdbcTemplate db,ObjectMapper json,String namespace,String consumer,String configHash){
        if(!namespace.matches("[A-Za-z0-9_-]{1,64}")||!consumer.matches("[A-Za-z0-9_-]{1,64}")||!configHash.matches("[a-f0-9]{64}"))throw new IllegalArgumentException("Invalid consumer configuration");
        this.commands=commands;this.blocking=blocking;this.jobs=jobs;this.db=db;this.json=json;this.namespace=namespace;this.consumer=consumer;this.configHash=configHash;
    }
    public String stream(boolean remove){return "q1:"+namespace+":stream:"+(remove?"remove":"build")+":v1";}
    public void initialize(){for(boolean remove:List.of(false,true)){
        try{commands.execute((org.springframework.data.redis.core.RedisCallback<String>)c->c.streamCommands().xGroupCreate(stream(remove).getBytes(StandardCharsets.UTF_8),IndexStreamPublisher.GROUP,ReadOffset.from("0"),true));}
        catch(RuntimeException e){
            boolean exists=false;for(Throwable c=e;c!=null;c=c.getCause())if(c.getMessage()!=null&&c.getMessage().contains("BUSYGROUP"))exists=true;
            if(!exists)throw e;
        }
        var groups=commands.opsForStream().groups(stream(remove));
        if(groups.size()!=1||!IndexStreamPublisher.GROUP.equals(groups.get(0).groupName()))throw new IllegalStateException("Unexpected index stream groups");
    }}
    public List<MapRecord<String,Object,Object>> read(int capacity){
        if(capacity<1||capacity>2)throw new IllegalArgumentException("Invalid worker capacity");
        String key=stream(turn++%10<8); // cleanup/build 8:2, while always polling both within ten bounded reads
        var result=blocking.opsForStream().read(Consumer.from(IndexStreamPublisher.GROUP,consumer),StreamReadOptions.empty().count(capacity).block(Duration.ofMillis(500)),StreamOffset.create(key,ReadOffset.lastConsumed()));
        return result==null?List.of():result;
    }
    public IndexJobs.Claim accept(String key,String id,Map<?,?> fields){
        if(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())throw new IllegalStateException("Transport ACK requires a committed SQL transaction");
        if(!Set.of(stream(false),stream(true)).contains(key))throw new IllegalArgumentException("Foreign stream");
        JsonNode message;
        try{
            Object payload=fields.get("payload");if(fields.size()!=1||!(payload instanceof String raw)||raw.getBytes(StandardCharsets.UTF_8).length>4096)throw new IllegalArgumentException();
            message=json.readTree(raw);IndexExecutionContracts.message(message);
            if(!namespace.equals(message.path("namespace").asText())||key.equals(stream(true))!=message.path("jobType").asText().equals("REMOVE_INDEX"))throw new IllegalArgumentException();
        }catch(Exception invalid){
            // Store only a bounded digest/classification, never untrusted payload/token/body.
            String hash=IndexManifest.textHash(fields.toString());
            db.update("INSERT INTO rag_index_message_failures(namespace,stream_key,message_id,payload_hash,error_code) VALUES(?,?,?,?,'INVALID_MESSAGE') ON DUPLICATE KEY UPDATE last_seen=UTC_TIMESTAMP(3),delivery_observations=delivery_observations+1",namespace,key,id,hash);
            ack(key,id);return new IndexJobs.Claim(null,true);
        }
        try{jobs.prepare(message,configHash);}
        catch(IllegalStateException rejected){
            // Preparation can durably cancel both channels on a rights change.
            // An exception alone never authorizes ACK.
            if(!jobs.acknowledge(message.path("jobId").asLong(),message.path("dispatchVersion").asLong()))throw rejected;
            ack(key,id);return new IndexJobs.Claim(null,true);
        }
        var claim=jobs.claim(message,id,consumer,configHash);if(claim.acknowledge())ack(key,id);return claim;
    }
    public void completed(String key,String id,IndexJobs.Lease lease){
        if(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())throw new IllegalStateException("Transport ACK requires a committed SQL transaction");
        if(jobs.acknowledge(lease.jobId(),lease.dispatchVersion()))ack(key,id);
    }
    private void ack(String key,String id){commands.opsForStream().acknowledge(key,IndexStreamPublisher.GROUP,id);}
    public long trim(boolean remove){Long result=commands.execute(TRIM,List.of(stream(remove)),IndexStreamPublisher.GROUP);return result==null?-1:result;}
    private static String text(Object value){return value instanceof byte[] bytes?new String(bytes,StandardCharsets.UTF_8):value.toString();}
    /** Redis 7 can return deleted PEL IDs; SQL maintenance/relay independently repairs their intent. */
    public List<MapRecord<String,Object,Object>> recover(boolean remove,int capacity){
        if(capacity<1||capacity>2)throw new IllegalArgumentException("Invalid recovery capacity");
        String key=stream(remove);var result=commands.execute(CLAIM,List.of(key),IndexStreamPublisher.GROUP,consumer,cursors.getOrDefault(key,"0-0"),Integer.toString(capacity));
        if(result==null||result.size()<2)throw new IllegalStateException("Invalid PEL response");cursors.put(key,text(result.get(0)));
        var records=new ArrayList<MapRecord<String,Object,Object>>();
        for(Object raw:(List<?>)result.get(1)){
            var pair=(List<?>)raw;var values=(List<?>)pair.get(1);Map<Object,Object> fields=new LinkedHashMap<>();for(int i=0;i<values.size();i+=2)fields.put(text(values.get(i)),text(values.get(i+1)));
            records.add(StreamRecords.newRecord().in(key).ofMap(fields).withId(RecordId.of(text(pair.get(0)))));
        }
        return records;
    }
}
