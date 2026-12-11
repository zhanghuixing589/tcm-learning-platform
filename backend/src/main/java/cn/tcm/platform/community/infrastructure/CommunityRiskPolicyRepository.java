package cn.tcm.platform.community.infrastructure;

import cn.tcm.platform.common.*;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.community.domain.CommunityRiskPolicy;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Repository;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;

@Repository
public class CommunityRiskPolicyRepository {
 private final ContentSupport sql;private final ObjectMapper json;
 public CommunityRiskPolicyRepository(ContentSupport sql,ObjectMapper json){this.sql=sql;this.json=json;}
 public void require(long actor){if(sql.count("SELECT COUNT(*) FROM sys_users WHERE id=? AND status='ACTIVE'",actor)!=1)throw ApiException.unauthorized();sql.require(actor,"community:risk-policy:manage");}
 public Map<String,Object> head(boolean lock){var r=sql.row("SELECT policy_id,lock_version FROM community_governance_policy_heads WHERE id=1"+(lock?" FOR SHARE":""));return map("policyId",sid(r.get("policy_id")),"lockVersion",r.get("lock_version"));}
 public CommunityRiskPolicy policy(long id){var r=sql.row("SELECT version_no,config FROM community_governance_policies WHERE id=?",id);try{return CommunityRiskPolicy.parse(id,((Number)r.get("version_no")).intValue(),json.readTree(r.get("config").toString()));}catch(com.fasterxml.jackson.core.JsonProcessingException error){throw new IllegalStateException("Stored risk policy is not valid JSON",error);}}
 public Map<String,Object> view(long id){var r=sql.row("SELECT * FROM community_governance_policies WHERE id=?",id);return map("policyId",sid(r.get("id")),"versionNo",r.get("version_no"),"config",policy(id).config(),"reason",r.get("reason"),"createdBy",sid(r.get("created_by")),"createdAt",utc(r.get("created_at")));}
 public PageResult<Map<String,Object>> list(int page,int size){int offset=PageResult.offset(page,size);var ids=sql.db.queryForList("SELECT id FROM community_governance_policies ORDER BY version_no DESC LIMIT ? OFFSET ?",Long.class,size,offset);return new PageResult<>(page,size,sql.count("SELECT COUNT(*) FROM community_governance_policies"),ids.stream().map(this::view).toList());}
 public long create(long actor,Object config,String reason){sql.row("SELECT id FROM community_governance_policy_heads WHERE id=1 FOR UPDATE");int version=sql.db.queryForObject("SELECT COALESCE(MAX(version_no),0)+1 FROM community_governance_policies",Integer.class);long id=sql.insert("INSERT INTO community_governance_policies(version_no,config,reason,created_by) VALUES(?,?,?,?)",version,cn.tcm.platform.community.application.CommunitySourceHash.json(config),reason,actor);sql.audit(actor,"RISK_POLICY_CREATED","COMMUNITY_RISK_POLICY",id);return id;}
 public void activate(long actor,long policy,int expected,String reason){var head=sql.row("SELECT lock_version FROM community_governance_policy_heads WHERE id=1 FOR UPDATE");if(number(head.get("lock_version"))!=expected)throw ApiException.conflict("风险政策已更新，请重新核对");policy(policy);sql.db.update("UPDATE community_governance_policy_heads SET policy_id=?,lock_version=lock_version+1,updated_by=?,updated_at=UTC_TIMESTAMP(3) WHERE id=1",policy,actor);sql.db.update("INSERT INTO sys_audit_logs(actor_id,trace_id,action,object_type,object_key,summary) VALUES(?,?, 'RISK_POLICY_ACTIVATED','COMMUNITY_RISK_POLICY',?,?)",actor,UUID.randomUUID().toString(),sid(policy),cn.tcm.platform.community.application.CommunitySourceHash.json(map("reason",reason)));}
}
