package cn.tcm.platform.source.infrastructure;

import cn.tcm.platform.source.domain.SourceLimits;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SourceConfiguration {
    @Bean public SourceLimits sourceLimits(
            @Value("${tcm.source.limits.max-original-bytes:52428800}") long original,
            @Value("${tcm.source.limits.max-expanded-bytes:209715200}") long expanded,
            @Value("${tcm.source.limits.max-archive-entries:5000}") int entries,
            @Value("${tcm.source.limits.max-compression-ratio:200}") int ratio) {
        return new SourceLimits(original,expanded,entries,ratio);
    }
}
