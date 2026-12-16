package cn.tcm.platform.qa.infrastructure;

import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.RedisCallback;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** One bounded XADD; group initialization never skips already queued entries. */
public final class IndexStreamPublisher implements IndexDispatchRelay.Publisher {
    public static final String GROUP="q1-index-workers-v1";
    private final StringRedisTemplate redis;
    public IndexStreamPublisher(StringRedisTemplate redis){this.redis=redis;}
    public String publish(IndexDispatchRepository.Publication p){
        try {
            redis.execute((RedisCallback<String>)c->c.streamCommands().xGroupCreate(p.streamKey().getBytes(StandardCharsets.UTF_8),GROUP,ReadOffset.from("0"),true));
        }catch(RuntimeException e){
            boolean exists=false;for(Throwable cause=e;cause!=null;cause=cause.getCause())if(cause.getMessage()!=null&&cause.getMessage().contains("BUSYGROUP"))exists=true;
            if(!exists)throw e;
        }
        var groups=redis.opsForStream().groups(p.streamKey());
        if(groups.size()!=1||!GROUP.equals(groups.get(0).groupName()))throw new IllegalStateException("Unexpected index stream group configuration");
        var id=redis.opsForStream().add(p.streamKey(),Map.of("payload",p.message()));
        if(id==null)throw new IllegalStateException("Missing stream receipt");return id.getValue();
    }
}
