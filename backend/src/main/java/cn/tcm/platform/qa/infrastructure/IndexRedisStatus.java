package cn.tcm.platform.qa.infrastructure;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import java.util.Map;

/** Explicit bounded check; never registered as global application readiness or business authorization. */
public final class IndexRedisStatus {
    private final ObjectProvider<StringRedisTemplate> cache,streams;
    IndexRedisStatus(ObjectProvider<StringRedisTemplate> cache,ObjectProvider<StringRedisTemplate> streams) { this.cache=cache;this.streams=streams; }
    // Diagnostic only. A page of jobs must not wait for one Redis timeout per row.
    private volatile long sampledUntil;
    private volatile String streamHealth="DISABLED";
    public synchronized String streamHealth(){
        if(System.currentTimeMillis()>=sampledUntil){
            streamHealth=check(streams);
            sampledUntil=System.currentTimeMillis()+3000;
        }
        return streamHealth;
    }
    public Map<String,String> check() { return Map.of("cache",check(cache),"streams",check(streams)); }
    private String check(ObjectProvider<StringRedisTemplate> provider) {
        var template=provider.getIfAvailable();if(template==null)return "DISABLED";
        try(var connection=template.getConnectionFactory().getConnection()) {
            return "PONG".equals(connection.ping())?"HEALTHY":"DEGRADED";
        } catch(Exception error) { return "DEGRADED"; }
    }
}
