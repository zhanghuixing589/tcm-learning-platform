package cn.tcm.platform.community.api;

import cn.tcm.platform.common.ApiResponse;
import cn.tcm.platform.community.application.CommunityGovernanceService;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;
import static cn.tcm.platform.content.ContentSupport.id;

@RestController @RequestMapping("/api/v1/community/governance/cases")
public class CommunityGovernanceController {
 private final CommunityGovernanceService cases;
 public CommunityGovernanceController(CommunityGovernanceService cases){this.cases=cases;}
 @GetMapping public ApiResponse<?> list(Principal actor,@RequestParam(required=false) String status,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int pageSize){return ApiResponse.ok(cases.list(id(actor.getName()),status,page,pageSize));}
 @GetMapping("/{caseId}") public ApiResponse<?> detail(Principal actor,@PathVariable String caseId,@RequestParam(defaultValue="1") int reportPage,@RequestParam(defaultValue="1") int eventPage,@RequestParam(defaultValue="20") int pageSize){return ApiResponse.ok(cases.detail(id(actor.getName()),id(caseId),reportPage,eventPage,pageSize));}
}
