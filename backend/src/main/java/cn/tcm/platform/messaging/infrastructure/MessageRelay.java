package cn.tcm.platform.messaging.infrastructure;

import cn.tcm.platform.common.ApiException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.connection.*;
import org.springframework.data.redis.connection.lettuce.*;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Component
@ConditionalOnProperty(name="tcm.messaging.enabled",havingValue="true")
public class MessageRelay {
    public record Hint(long owner,String eventId,String userSeq,String type) {}
    private final Map<String,MessageSockets.Grant> local=new ConcurrentHashMap<>();
    private final ObjectProvider<MessageSockets> sockets;
    private final StringRedisTemplate redis;
    private final LettuceConnectionFactory factory;
    private static final DefaultRedisScript<String> CONSUME=new DefaultRedisScript<>(
            "local g=redis.call('GET',KEYS[1]); if g then redis.call('DEL',KEYS[1]) end; return g",String.class);
    private final String prefix;
    private final ObjectMapper json;
    private final Clock clock;
    private RedisMessageListenerContainer listener;

    public MessageRelay(Environment env, ObjectProvider<MessageSockets> sockets, ObjectMapper json, Clock clock) {
        this.sockets=sockets; this.json=json; this.clock=clock;
        String namespace=env.getProperty("tcm.messaging.redis.namespace","");
        prefix="tcm:messaging:"+namespace+":";
        if(namespace.isBlank()) { factory=null; redis=null; return; }
        String host=env.getProperty("tcm.messaging.redis.host","127.0.0.1");
        boolean tls=env.getProperty("tcm.messaging.redis.ssl",Boolean.class,false);
        String password=env.getRequiredProperty("tcm.messaging.redis.password");
        if(!namespace.matches("[a-zA-Z0-9_-]{1,64}") || password.length()<16 ||
                (!tls && !Set.of("localhost","127.0.0.1","::1").contains(host)))
            throw new IllegalArgumentException("Invalid messaging Redis configuration");
        var server=new RedisStandaloneConfiguration(host,env.getRequiredProperty("tcm.messaging.redis.port",Integer.class));
        server.setPassword(RedisPassword.of(password));
        if(env.containsProperty("tcm.messaging.redis.username")) server.setUsername(env.getProperty("tcm.messaging.redis.username"));
        var options=LettuceClientConfiguration.builder().commandTimeout(Duration.ofSeconds(2))
                .clientOptions(io.lettuce.core.ClientOptions.builder().requestQueueSize(64)
                  .socketOptions(io.lettuce.core.SocketOptions.builder().connectTimeout(Duration.ofSeconds(1)).build()).build());
        if(tls) options.useSsl();
        factory=new LettuceConnectionFactory(server,options.build());
        factory.afterPropertiesSet();
        redis=new StringRedisTemplate(factory);
    }

    @Scheduled(fixedDelay=30000)
    public void purge() { local.entrySet().removeIf(e->!clock.instant().isBefore(e.getValue().expires())); }

    String store(MessageSockets.Grant grant) {
        String key=UUID.randomUUID().toString();
        if(redis==null) {
            purge();
            if(local.size()>=10000) throw unavailable();
            local.put(key,grant);
        } else try {
            redis.opsForValue().set(prefix+"ticket:"+key,json.writeValueAsString(grant),Duration.ofSeconds(30));
        } catch(Exception e) { throw unavailable(); }
        return key;
    }

    MessageSockets.Grant take(String key) throws Exception {
        if(!key.matches("[a-f0-9-]{36}")) return null;
        if(redis==null) return local.remove(key);
        String grant=redis.execute(CONSUME,List.of(prefix+"ticket:"+key));
        return grant==null?null:json.readValue(grant,MessageSockets.Grant.class);
    }

    private ApiException unavailable() { return new ApiException(503,"SYNC_UNAVAILABLE","请通过消息同步刷新"); }

    @Scheduled(fixedDelay=15000)
    public synchronized void subscribe() {
        if(redis==null || listener!=null) return;
        var next=new RedisMessageListenerContainer();
        next.setConnectionFactory(Objects.requireNonNull(redis.getConnectionFactory()));
        next.addMessageListener((message,pattern)->{
            try { sockets.getObject().hint(json.readValue(message.getBody(),Hint.class)); }
            catch(Exception ignored) { /* Invalid hints cannot advance a cursor. */ }
        },new ChannelTopic(prefix+"events"));
        try {
            next.afterPropertiesSet();
            next.start();
            listener=next;
        } catch(Exception e) { destroy(next); }
    }
    private void destroy(RedisMessageListenerContainer value) {
        try { value.destroy(); } catch(Exception ignored) { /* closed */ }
    }
    @PreDestroy synchronized void stop() { if(listener!=null) destroy(listener); if(factory!=null) factory.destroy(); }

    public void publish(Hint hint) throws Exception {
        if(redis==null) sockets.getObject().hint(hint);
        else redis.convertAndSend(prefix+"events",json.writeValueAsString(hint));
    }
}
