package cn.tcm.platform.community.api;

import cn.tcm.platform.common.ApiResponse;
import cn.tcm.platform.community.application.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;
import static cn.tcm.platform.content.ContentSupport.id;

@RestController @RequestMapping("/api/v1")
public class CommunityRiskController {
 private final CommunityRiskReadService reads;private final CommunityRiskReviewService reviews;
 public CommunityRiskController(CommunityRiskReadService reads,CommunityRiskReviewService reviews){this.reads=reads;this.reviews=reviews;}
 public record DecisionInput(@NotNull @Min(0) Integer lockVersion,@NotNull @Min(0) Integer targetLockVersion,@NotBlank @Pattern(regexp="RELEASE|RETURN|ACKNOWLEDGE|OPEN_CASE|RECUSE") String outcome,@NotBlank @Size(max=2000) String reason,@NotNull Boolean conflictFree){}
 public record WithdrawInput(@NotNull @Min(0) Integer lockVersion,@NotNull @Min(0) Integer targetLockVersion,@NotBlank @Size(max=2000) String reason){}
 public record RecheckInput(@NotNull @Min(0) Integer lockVersion,@NotNull @Min(0) Integer targetLockVersion,@NotBlank @Pattern(regexp="RECHECK") String outcome,@NotBlank @Size(max=2000) String reason,@NotNull Boolean conflictFree){}
 @GetMapping("/me/community/risk-evaluations") public ApiResponse<?> ownList(Principal actor,@RequestParam(required=false) String status,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int pageSize){return ApiResponse.ok(reads.list(id(actor.getName()),false,status,page,pageSize));}
 @GetMapping("/me/community/risk-evaluations/{evaluationId}") public ApiResponse<?> own(Principal actor,@PathVariable String evaluationId,@RequestParam(defaultValue="1") int eventPage){return ApiResponse.ok(reads.detail(id(actor.getName()),id(evaluationId),false,eventPage));}
 @GetMapping("/community/governance/risks") public ApiResponse<?> queue(Principal actor,@RequestParam(required=false) String status,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int pageSize){return ApiResponse.ok(reads.list(id(actor.getName()),true,status,page,pageSize));}
 @GetMapping("/community/governance/risks/{evaluationId}") public ApiResponse<?> task(Principal actor,@PathVariable String evaluationId,@RequestParam(defaultValue="1") int eventPage){return ApiResponse.ok(reads.detail(id(actor.getName()),id(evaluationId),true,eventPage));}
 @PostMapping("/community/governance/risks/{evaluationId}/decisions") public ApiResponse<?> decide(Principal actor,@PathVariable String evaluationId,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody DecisionInput input){return ApiResponse.ok(reviews.decide(id(actor.getName()),id(evaluationId),key,new CommunityRiskReviewService.DecisionInput(input.lockVersion(),input.targetLockVersion(),input.outcome(),input.reason(),input.conflictFree())));}
 @PostMapping("/me/community/risk-evaluations/{evaluationId}/withdrawals") public ApiResponse<?> withdraw(Principal actor,@PathVariable String evaluationId,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody WithdrawInput input){return ApiResponse.ok(reviews.withdraw(id(actor.getName()),id(evaluationId),key,new CommunityRiskReviewService.WithdrawInput(input.lockVersion(),input.targetLockVersion(),input.reason())));}
 @PostMapping("/community/governance/risks/{evaluationId}/rechecks") @ResponseStatus(org.springframework.http.HttpStatus.CREATED) public ApiResponse<?> recheck(Principal actor,@PathVariable String evaluationId,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody RecheckInput input){return ApiResponse.ok(reviews.recheck(id(actor.getName()),id(evaluationId),key,new CommunityRiskReviewService.DecisionInput(input.lockVersion(),input.targetLockVersion(),input.outcome(),input.reason(),input.conflictFree())));}
}
