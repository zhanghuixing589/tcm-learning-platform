package cn.tcm.platform.messaging.application;

import cn.tcm.platform.common.PageResult;
import java.time.Instant;
import java.util.Map;

/** Internal port for the existing authenticated operations API. Never accept a client-supplied owner. */
public interface NotificationInbox {
    PageResult<Map<String, Object>> list(long owner, String status, int page, int size, Instant now);
    long unread(long owner, Instant now);
    Map<String, Object> own(long owner, long id, Instant now);
    Map<String, Object> read(long owner, long id, Instant now);
}
