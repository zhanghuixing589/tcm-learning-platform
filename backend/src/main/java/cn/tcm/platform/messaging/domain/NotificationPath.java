package cn.tcm.platform.messaging.domain;

import java.net.URI;

public final class NotificationPath {
 private NotificationPath() {}
 public static String safePath(Object value){
  if(value==null)return null;String path=value.toString();
  try {var uri=URI.create(path);String decoded=uri.getPath();if(path.length()>512||!path.startsWith("/")||path.startsWith("//")||uri.isAbsolute()||uri.getRawAuthority()!=null||decoded==null||decoded.startsWith("//")||path.indexOf('\\')>=0||decoded.indexOf('\\')>=0||path.codePoints().anyMatch(Character::isISOControl)||decoded.codePoints().anyMatch(Character::isISOControl))return null;return path;}catch(IllegalArgumentException e){return null;}
 }
}
