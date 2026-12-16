package cn.tcm.platform.qa.infrastructure;

import io.lettuce.core.ClientOptions;
import io.lettuce.core.SocketOptions;
import io.lettuce.core.resource.ClientResources;
import io.lettuce.core.resource.DefaultClientResources;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.data.redis.connection.RedisPassword;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import java.time.Duration;

@Configuration(proxyBeanMethods=false)
public class IndexRedisConfiguration {
    @Bean IndexRedisProperties indexRedisProperties(Environment environment) { return IndexRedisProperties.from(environment); }
    static class Enabled implements Condition {
        public boolean matches(ConditionContext c, AnnotatedTypeMetadata m) {
            return c.getEnvironment().getProperty("tcm.index.redis.cache-enabled",Boolean.class,false)
                || c.getEnvironment().getProperty("tcm.index.redis.streams-enabled",Boolean.class,false);
        }
    }
    @Bean(destroyMethod="shutdown") @Conditional(Enabled.class)
    ClientResources indexRedisClientResources() {
        return DefaultClientResources.builder().ioThreadPoolSize(2).computationThreadPoolSize(2).build();
    }
    private LettuceConnectionFactory factory(IndexRedisProperties.Endpoint e,ClientResources resources,boolean blocking) {
        var server=new RedisStandaloneConfiguration(e.host(),e.port());
        server.setUsername(e.username());server.setPassword(RedisPassword.of(e.password()));
        var options=ClientOptions.builder().requestQueueSize(32)
            .disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS)
            .socketOptions(SocketOptions.builder().connectTimeout(Duration.ofSeconds(1)).build()).build();
        var builder=LettuceClientConfiguration.builder().clientResources(resources).clientOptions(options)
            .commandTimeout(Duration.ofSeconds(2)).shutdownTimeout(Duration.ofMillis(100));
        if(e.ssl()) builder.useSsl();
        var factory=new LettuceConnectionFactory(server,builder.build());
        factory.setShareNativeConnection(!blocking);factory.setEagerInitialization(false);
        return factory;
    }
    @Bean @ConditionalOnProperty(name="tcm.index.redis.cache-enabled",havingValue="true")
    LettuceConnectionFactory cacheConnectionFactory(IndexRedisProperties p,ClientResources r) { return factory(p.cache(),r,false); }
    @Bean @ConditionalOnProperty(name="tcm.index.redis.streams-enabled",havingValue="true")
    LettuceConnectionFactory streamCommandsConnectionFactory(IndexRedisProperties p,ClientResources r) { return factory(p.streams(),r,false); }
    @Bean @ConditionalOnProperty(name="tcm.index.redis.streams-enabled",havingValue="true")
    LettuceConnectionFactory streamBlockingConnectionFactory(IndexRedisProperties p,ClientResources r) { return factory(p.streams(),r,true); }
    @Bean @ConditionalOnProperty(name="tcm.index.redis.cache-enabled",havingValue="true")
    StringRedisTemplate cacheRedisTemplate(@Qualifier("cacheConnectionFactory") LettuceConnectionFactory f) { return new StringRedisTemplate(f); }
    @Bean @ConditionalOnProperty(name="tcm.index.redis.streams-enabled",havingValue="true")
    StringRedisTemplate streamCommandsRedisTemplate(@Qualifier("streamCommandsConnectionFactory") LettuceConnectionFactory f) { return new StringRedisTemplate(f); }
    @Bean @ConditionalOnProperty(name="tcm.index.redis.streams-enabled",havingValue="true")
    StringRedisTemplate streamBlockingRedisTemplate(@Qualifier("streamBlockingConnectionFactory") LettuceConnectionFactory f) { return new StringRedisTemplate(f); }
    @Bean IndexRedisStatus indexRedisStatus(@Qualifier("cacheRedisTemplate") ObjectProvider<StringRedisTemplate> cache,
        @Qualifier("streamCommandsRedisTemplate") ObjectProvider<StringRedisTemplate> streams) { return new IndexRedisStatus(cache,streams); }
}
