package cn.tcm.platform.qa;

import cn.tcm.platform.qa.infrastructure.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.*;
import org.springframework.jdbc.core.*;
import java.time.Duration;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class IndexSummaryCacheIntegrationTest {
    @Test @SuppressWarnings("unchecked") void versionedAggregatesAvoidRepeatedSqlAndSurviveFailure(){
        var db=mock(JdbcTemplate.class);
        var redis=mock(StringRedisTemplate.class);
        ValueOperations<String,String> values=mock(ValueOperations.class);
        ObjectProvider<StringRedisTemplate> provider=mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(redis);when(redis.opsForValue()).thenReturn(values);
        var store=new HashMap<String,String>();
        when(values.get(anyString())).thenAnswer(i->store.get(i.getArgument(0,String.class)));
        when(values.setIfAbsent(anyString(),anyString(),any(Duration.class))).thenReturn(true);
        doAnswer(i->{store.put(i.getArgument(0),i.getArgument(1));return null;}).when(values).set(anyString(),anyString(),any(Duration.class));
        var sql=new IndexSummaryCache.Summary("1",1,5,3,0,0);
        when(db.queryForObject(anyString(),any(RowMapper.class),eq(9L))).thenReturn(sql);
        var p=new IndexRedisProperties(false,false,"fixture",null,null);
        var first=new IndexSummaryCache(provider,p,new ObjectMapper(),db);
        var second=new IndexSummaryCache(provider,p,new ObjectMapper(),db);
        assertThat(first.job(9,1,false)).isEqualTo(sql);
        assertThat(second.job(9,1,false)).isEqualTo(sql);
        verify(db,times(1)).queryForObject(anyString(),any(RowMapper.class),eq(9L));
        second.job(9,2,false);
        for(String invalid:List.of("broken","x".repeat(33000),"{}")){
            store.put("q1:fixture:cache:v1:job-progress:9:1",invalid);
            assertThat(first.job(9,1,false)).isEqualTo(sql);
        }
        when(values.get(anyString())).thenThrow(new IllegalStateException());
        assertThat(first.job(9,1,false)).isEqualTo(sql);
        verify(db,times(6)).queryForObject(anyString(),any(RowMapper.class),eq(9L));
        assertThat(first.metrics().get("fallback")).isOne();
        when(redis.delete(anyString())).thenThrow(new IllegalStateException("DEL unavailable"));
        assertThatCode(()->second.evictJob(9,1)).doesNotThrowAnyException();
        verify(redis).delete("q1:fixture:cache:v1:job-progress:9:1");
        assertThat(second.job(9,1,false)).isEqualTo(sql);
        verify(db,times(7)).queryForObject(anyString(),any(RowMapper.class),eq(9L));
    }
}
