package cn.tcm.platform.qa.infrastructure;

import cn.tcm.platform.qa.application.IndexJobs;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.*;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.UUID;

/** The scheduler requires the real SQL commit worker and both jobs switches. */
@Configuration(proxyBeanMethods=false)
@ConditionalOnProperty(name={"tcm.jobs.enabled","tcm.index.jobs-enabled"},havingValue="true")
public class IndexWorkerConfiguration {
    @Bean IndexStreamConsumer indexStreamConsumer(@Qualifier("streamCommandsRedisTemplate") StringRedisTemplate commands,@Qualifier("streamBlockingRedisTemplate") StringRedisTemplate blocking,IndexJobs jobs,JdbcTemplate db,ObjectMapper json,IndexRedisProperties properties,Environment env){
        return new IndexStreamConsumer(commands,blocking,jobs,db,json,properties.namespace(),"worker_"+UUID.randomUUID().toString().replace("-",""),env.getRequiredProperty("tcm.index.config-hash"));
    }
    @Bean @ConditionalOnBean(IndexScheduler.Work.class)
    IndexScheduler indexScheduler(IndexJobs jobs,IndexStreamConsumer consumer,IndexScheduler.Work work){return new IndexScheduler(jobs,consumer,work);}
}
