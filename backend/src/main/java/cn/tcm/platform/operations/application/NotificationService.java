package cn.tcm.platform.operations.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.common.PageResult;
import cn.tcm.platform.operations.infrastructure.NotificationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import cn.tcm.platform.messaging.application.NotificationInbox;
import java.util.*;

@Service
public class NotificationService {
 private final NotificationRepository repository;private final Clock clock;
 private final NotificationInbox inbox;
 public NotificationService(NotificationRepository repository,Clock clock,NotificationInbox inbox){this.inbox=inbox;this.repository=repository;this.clock=clock;}
 @Transactional(readOnly=true) public PageResult<Map<String,Object>> list(long actor,String status,int page,int size){repository.active(actor,false);if(!Set.of("ALL","UNREAD","READ").contains(status))throw ApiException.invalid("通知筛选状态无效");return inbox.list(actor,status,page,size,clock.instant());}
 @Transactional(readOnly=true) public Map<String,Object> own(long actor,long id){repository.active(actor,false);return inbox.own(actor,id,clock.instant());}
 @Transactional(readOnly=true) public Map<String,Object> unread(long actor){repository.active(actor,false);return Map.of("count",inbox.unread(actor,clock.instant()));}
 @Transactional public Map<String,Object> read(long actor,long id){repository.active(actor,true);return inbox.read(actor,id,clock.instant());}
}
