package cn.tcm.platform.operations.infrastructure;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.common.PageResult;
import cn.tcm.platform.content.ContentSupport;
import org.springframework.stereotype.Repository;
import java.net.URI;
import java.time.*;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;

@Repository
public class NotificationRepository {
 private final ContentSupport sql;
 public NotificationRepository(ContentSupport sql){this.sql=sql;}
 public void active(long user,boolean lock){var rows=sql.db.queryForList("SELECT status FROM sys_users WHERE id=?"+(lock?" FOR UPDATE":""),String.class,user);if(rows.isEmpty()||!"ACTIVE".equals(rows.get(0)))throw ApiException.unauthorized();}
 public static String safePath(Object value){
  if(value==null)return null;String path=value.toString();
  try {var uri=URI.create(path);String decoded=uri.getPath();if(path.length()>512||!path.startsWith("/")||path.startsWith("//")||uri.isAbsolute()||uri.getRawAuthority()!=null||decoded==null||decoded.startsWith("//")||path.indexOf('\\')>=0||decoded.indexOf('\\')>=0||path.codePoints().anyMatch(Character::isISOControl)||decoded.codePoints().anyMatch(Character::isISOControl))return null;return path;}catch(IllegalArgumentException e){return null;}
 }
 private static Map<String,Object> view(Map<String,Object> n){return map("id",sid(n.get("id")),"kind",n.get("kind"),"title",n.get("title"),"body",n.get("body"),"resourceId",sid(n.get("resource_id")),"relativePath",safePath(n.get("relative_path")),"readAt",utc(n.get("read_at")),"createdAt",utc(n.get("created_at")));}
 public Map<String,Object> own(long user,long id){return view(sql.row("SELECT * FROM user_notifications WHERE user_id=? AND id=?",user,id));}
 public long unread(long user){return sql.count("SELECT COUNT(*) FROM user_notifications WHERE user_id=? AND read_at IS NULL",user);}
 public PageResult<Map<String,Object>> list(long user,String status,int page,int size){
  int offset=PageResult.offset(page,size);String where=" WHERE user_id=?"+("UNREAD".equals(status)?" AND read_at IS NULL":"READ".equals(status)?" AND read_at IS NOT NULL":"");
  long count=sql.count("SELECT COUNT(*) FROM user_notifications"+where,user);
  return new PageResult<>(page,size,count,sql.db.queryForList("SELECT * FROM user_notifications"+where+" ORDER BY id DESC LIMIT ? OFFSET ?",user,size,offset).stream().map(NotificationRepository::view).toList());
 }
 public Map<String,Object> read(long user,long id,Instant at){own(user,id);sql.db.update("UPDATE user_notifications SET read_at=? WHERE user_id=? AND id=? AND read_at IS NULL",LocalDateTime.ofInstant(at,ZoneOffset.UTC),user,id);return own(user,id);}
 /** Insert once: retrying a result must never move its notice time or appeal window. */
 public Map<String,Object> send(long user,String event,String kind,String title,String body,String path,Long resource,Instant at){
  if(path!=null&&safePath(path)==null)throw ApiException.invalid("通知链接必须为合法站内路径");
  sql.db.update("INSERT INTO user_notifications(user_id,event_key,kind,title,body,relative_path,resource_id,created_at) VALUES(?,?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE id=id",user,event,kind,title,body,path,resource,LocalDateTime.ofInstant(at,ZoneOffset.UTC));
  return sql.row("SELECT id,created_at FROM user_notifications WHERE user_id=? AND event_key=?",user,event);
 }
}
