package cn.tcm.platform.community.infrastructure;

import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.community.application.CommunityCircleEvaluation;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.slf4j.*;

@Component
@ConditionalOnProperty(name="tcm.circles.scheduler-enabled",havingValue="true",matchIfMissing=true)
public class CommunityCircleScheduler {
 private static final Logger log=LoggerFactory.getLogger(CommunityCircleScheduler.class);
 private final ContentSupport sql;private final CommunityCircleEvaluation evaluation;
 public CommunityCircleScheduler(ContentSupport sql,CommunityCircleEvaluation evaluation){this.sql=sql;this.evaluation=evaluation;}
 @Scheduled(fixedDelayString="${tcm.circles.scan-delay:60000}") public void scan(){
  for(long id:sql.db.queryForList("SELECT id FROM community_circles WHERE lifecycle='OBSERVING' AND management_status='MANAGED' AND deadline<=UTC_TIMESTAMP(3) ORDER BY id LIMIT 100",Long.class)){
   try{evaluation.evaluate(id);}catch(Exception e){log.warn("Circle {} evaluation deferred: {}",id,e.getClass().getSimpleName());}
  }
 }
}
