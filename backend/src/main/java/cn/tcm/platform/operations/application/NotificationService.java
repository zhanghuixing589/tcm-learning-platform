package cn.tcm.platform.operations.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.common.PageResult;
import cn.tcm.platform.operations.infrastructure.NotificationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.util.*;

@Service
public class NotificationService {
 private final NotificationRepository repository;private final Clock clock;
 public NotificationService(NotificationRepository repository,Clock clock){this.repository=repository;this.clock=clock;}
 @Transactional(readOnly=true) public PageResult<Map<String,Object>> list(long actor,String status,int page,int size){repository.active(actor,false);if(!Set.of("ALL","UNREAD","READ").contains(status))throw ApiException.invalid("通知筛选状态无效");return repository.list(actor,status,page,size);}
 @Transactional(readOnly=true) public Map<String,Object> own(long actor,long id){repository.active(actor,false);return repository.own(actor,id);}
 @Transactional(readOnly=true) public Map<String,Object> unread(long actor){repository.active(actor,false);return Map.of("count",repository.unread(actor));}
 @Transactional public Map<String,Object> read(long actor,long id){repository.active(actor,true);return repository.read(actor,id,clock.instant());}
}
