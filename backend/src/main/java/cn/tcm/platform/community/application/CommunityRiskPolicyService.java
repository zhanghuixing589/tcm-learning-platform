package cn.tcm.platform.community.application;

import cn.tcm.platform.common.*;
import cn.tcm.platform.community.domain.*;
import cn.tcm.platform.community.infrastructure.CommunityRiskPolicyRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;

@Service
public class CommunityRiskPolicyService {
 private final CommunityRiskPolicyRepository repository;private final CommunityWriteGuard writes;
 public CommunityRiskPolicyService(CommunityRiskPolicyRepository repository,CommunityWriteGuard writes){this.repository=repository;this.writes=writes;}
 @Transactional(readOnly=true) public Map<String,Object> head(long actor){repository.require(actor);return repository.head(false);}
 @Transactional(readOnly=true) public Map<String,Object> get(long actor,long id){repository.require(actor);return repository.view(id);}
 @Transactional(readOnly=true) public PageResult<Map<String,Object>> list(long actor,int page,int size){repository.require(actor);return repository.list(page,size);}
 public Map<String,Object> create(long actor,String key,JsonNode config,String reason){var valid=CommunityRiskPolicy.parse(1,1,config);String note=reason(reason);return writes.execute(actor,List.of(),"RISK_POLICY_CREATE",key,CommunitySourceHash.canonical(map("config",valid.config(),"reason",note)),null,()->repository.require(actor),()->new CommunityWriteGuard.Result("RISK_POLICY",repository.create(actor,valid.config(),note),201),r->get(actor,r.id()));}
 public Map<String,Object> activate(long actor,String key,long policy,Integer version,String reason){if(version==null||version<0)throw ApiException.invalid("必须提供非负政策锁版本");String note=reason(reason);return writes.execute(actor,List.of(),"RISK_POLICY_ACTIVATE",key,CommunitySourceHash.canonical(map("policyId",sid(policy),"lockVersion",version,"reason",note)),null,()->repository.require(actor),()->{repository.activate(actor,policy,version,note);return new CommunityWriteGuard.Result("RISK_POLICY_HEAD",1,200);},r->head(actor));}
 @Transactional(readOnly=true) public Map<String,Object> preview(long actor,long policy,String target,String title,String body){repository.require(actor);var r=CommunityRiskEvaluator.evaluate(repository.policy(policy),target,title,body);return map("policyId",sid(r.policyId()),"versionNo",r.versionNo(),"disposition",r.disposition(),"reviewClass",r.reviewClass(),"matches",r.matches(),"policySnapshot",r.policySnapshot(),"professionallyVerified",false);}
 private static String reason(String raw){if(raw==null||raw.indexOf(0)>=0||raw.strip().isEmpty()||CommunityTextValidator.chars(raw)>1000)throw ApiException.invalid("政策变更理由必须为1至1000字符且无NUL");return raw.strip();}
}
