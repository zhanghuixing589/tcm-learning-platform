package cn.tcm.platform.community.api;

import cn.tcm.platform.common.ApiResponse;
import cn.tcm.platform.community.application.*;
import cn.tcm.platform.community.api.CommunityWorkflowDtos.*;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import java.security.Principal;
import static cn.tcm.platform.content.ContentSupport.id;

@RestController @RequestMapping("/api/v1")
public class CommunityWorkflowController {
 private final CommunityDecisionService decisions;private final CommunityAppealService appeals;private final CommunityCorrectionService corrections;private final CommunityCaseReadService reads;
 public CommunityWorkflowController(CommunityDecisionService decisions,CommunityAppealService appeals,CommunityCorrectionService corrections,CommunityCaseReadService reads){this.decisions=decisions;this.appeals=appeals;this.corrections=corrections;this.reads=reads;}
 @PostMapping("/community/governance/cases/{caseId}/decisions") @ResponseStatus(HttpStatus.CREATED)
 public ApiResponse<?> decide(Principal actor,@PathVariable String caseId,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody DecisionInput input){return ApiResponse.ok(decisions.decide(id(actor.getName()),id(caseId),key,input));}
 @PostMapping("/community/governance/cases/{caseId}/referrals")
 public ApiResponse<?> refer(Principal actor,@PathVariable String caseId,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody ReferralInput input){return ApiResponse.ok(decisions.refer(id(actor.getName()),id(caseId),key,input));}
 @PostMapping("/community/governance/cases/{caseId}/recusals")
 public ApiResponse<?> recuse(Principal actor,@PathVariable String caseId,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody RecusalInput input){return ApiResponse.ok(decisions.recuse(id(actor.getName()),id(caseId),key,input));}
 @GetMapping("/me/community/cases")
 public ApiResponse<?> mine(Principal actor,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int pageSize){return ApiResponse.ok(reads.mine(id(actor.getName()),page,pageSize));}
 @GetMapping("/me/community/cases/{caseId}")
 public ApiResponse<?> own(Principal actor,@PathVariable String caseId,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int pageSize){return ApiResponse.ok(reads.own(id(actor.getName()),id(caseId),page,pageSize));}
 @PostMapping("/me/community/cases/{caseId}/appeals") @ResponseStatus(HttpStatus.CREATED)
 public ApiResponse<?> appeal(Principal actor,@PathVariable String caseId,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody RequestInput input){return ApiResponse.ok(appeals.submit(id(actor.getName()),id(caseId),key,input,false));}
 @PostMapping("/me/community/cases/{caseId}/late-intakes") @ResponseStatus(HttpStatus.CREATED)
 public ApiResponse<?> late(Principal actor,@PathVariable String caseId,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody RequestInput input){return ApiResponse.ok(appeals.submit(id(actor.getName()),id(caseId),key,input,true));}
 @PostMapping("/me/community/cases/{caseId}/corrections") @ResponseStatus(HttpStatus.CREATED)
 public ApiResponse<?> correction(Principal actor,@PathVariable String caseId,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody RequestInput input){return ApiResponse.ok(corrections.submit(id(actor.getName()),id(caseId),key,input));}
 @PostMapping("/community/governance/appeals/{requestId}/decisions") @ResponseStatus(HttpStatus.CREATED)
 public ApiResponse<?> review(Principal actor,@PathVariable String requestId,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody ReviewInput input){return ApiResponse.ok(appeals.review(id(actor.getName()),id(requestId),key,input));}
 @PostMapping("/community/governance/late-intakes/{requestId}/decisions")
 public ApiResponse<?> intake(Principal actor,@PathVariable String requestId,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody IntakeReviewInput input){return ApiResponse.ok(appeals.reviewIntake(id(actor.getName()),id(requestId),key,input));}
 @PostMapping("/community/governance/corrections/{requestId}/decisions")
 public ApiResponse<?> correctionReview(Principal actor,@PathVariable String requestId,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody CorrectionReviewInput input){return ApiResponse.ok(corrections.review(id(actor.getName()),id(requestId),key,input));}
}
