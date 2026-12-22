package cn.tcm.platform.operations.infrastructure;

import cn.tcm.platform.common.ApiException;
import static cn.tcm.platform.messaging.domain.NotificationPath.safePath;
import cn.tcm.platform.content.ContentSupport;
import org.springframework.stereotype.Repository;
import java.time.*;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;

@Repository
public class NotificationRepository {
 /** Call inside the business command after its state transition. */
 public static void receipt(org.springframework.jdbc.core.JdbcTemplate db,long user,String kind,long object,
                            String title,String body,String path){
  if(safePath(path)==null)throw ApiException.invalid("通知路径无效");
  db.update("""
      INSERT INTO user_notifications(user_id,event_key,kind,title,body,relative_path)
      VALUES(?,?,?,?,?,?) ON DUPLICATE KEY UPDATE id=id
      """,user,kind+":"+object,kind,title,body,path);
 }
 private final ContentSupport sql;
 public NotificationRepository(ContentSupport sql){this.sql=sql;}
 public void active(long user,boolean lock){var rows=sql.db.queryForList("SELECT status FROM sys_users WHERE id=?"+(lock?" FOR UPDATE":""),String.class,user);if(rows.isEmpty()||!"ACTIVE".equals(rows.get(0)))throw ApiException.unauthorized();}
 /** Insert once: retrying a result must never move its notice time or appeal window. */
 public Map<String,Object> send(long user,String event,String kind,String title,String body,String path,Long resource,Instant at){
  if(path!=null&&safePath(path)==null)throw ApiException.invalid("通知链接必须为合法站内路径");
  sql.db.update("INSERT INTO user_notifications(user_id,event_key,kind,title,body,relative_path,resource_id,created_at) VALUES(?,?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE id=id",user,event,kind,title,body,path,resource,LocalDateTime.ofInstant(at,ZoneOffset.UTC));
  return sql.row("SELECT id,created_at FROM user_notifications WHERE user_id=? AND event_key=?",user,event);
 }
}
