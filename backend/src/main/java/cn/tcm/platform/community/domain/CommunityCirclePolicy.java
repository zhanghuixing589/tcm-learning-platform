package cn.tcm.platform.community.domain;

import cn.tcm.platform.common.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;

/** Immutable policy; an observing owner slot always has the confirmed hard maximum of one. */
public record CommunityCirclePolicy(long id,int minAccountDays,int minPublicPosts,int observationDays,int extensionDays,
                                    int minMembers,int minEstablishedMembers,int minAuthors,int minPosts) {
 public static CommunityCirclePolicy parse(long id,JsonNode n){
  var keys=Set.of("minAccountDays","minPublicPosts","observationDays","extensionDays","minMembers","minEstablishedMembers","minAuthors","minPosts");
  if(n==null||!n.isObject()||n.size()!=keys.size())throw ApiException.invalid("圈子政策字段不完整");
  n.fieldNames().forEachRemaining(k->{if(!keys.contains(k))throw ApiException.invalid("未知圈子政策字段");});
  for(String k:keys)if(!n.path(k).isIntegralNumber()||!n.path(k).canConvertToInt()||n.path(k).asInt()<1||n.path(k).asInt()>(k.endsWith("Days")?365:10000))throw ApiException.invalid("圈子政策阈值超出范围");
  if(n.path("minEstablishedMembers").asInt()>n.path("minMembers").asInt()||n.path("minAuthors").asInt()>n.path("minPosts").asInt())throw ApiException.invalid("圈子政策成员或作者阈值矛盾");
  return new CommunityCirclePolicy(id,n.path("minAccountDays").asInt(),n.path("minPublicPosts").asInt(),n.path("observationDays").asInt(),n.path("extensionDays").asInt(),n.path("minMembers").asInt(),n.path("minEstablishedMembers").asInt(),n.path("minAuthors").asInt(),n.path("minPosts").asInt());
 }
}
