package cn.tcm.platform.community.application;

import cn.tcm.platform.common.PageResult;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.community.infrastructure.CommunityGovernanceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
@Transactional(readOnly=true,isolation=Isolation.READ_COMMITTED)
public class CommunityGovernanceService {
 private final CommunityGovernanceRepository reports;private final ContentSupport sql;private final CommunitySectionService permissions;private final CommunityCaseReadService reads;
 public CommunityGovernanceService(CommunityGovernanceRepository reports,ContentSupport sql,CommunitySectionService permissions,CommunityCaseReadService reads){this.reports=reports;this.sql=sql;this.permissions=permissions;this.reads=reads;}
 private void require(long actor){permissions.requireActive(actor);sql.require(actor,"community:case:manage");}
 public PageResult<Map<String,Object>> list(long actor,String status,int page,int size){permissions.requireActive(actor);if(!sql.has(actor,CommunityDecisionService.MANAGE)&&!sql.has(actor,CommunityDecisionService.APPEAL))sql.require(actor,CommunityDecisionService.MANAGE);return reports.cases(CommunityReportService.filter(status,Set.of("OPEN","APPEAL_PENDING","DECIDED","CLOSED","WAITING_PROFESSIONAL")),page,size,sql.has(actor,CommunityDecisionService.MANAGE)?null:actor);}
 public Map<String,Object> detail(long actor,long id,int reportPage,int eventPage,int size){reads.authorizeInternal(actor,id);return reads.enrich(actor,id,reports.detail(id,reportPage,eventPage,size),eventPage,size);}
}
