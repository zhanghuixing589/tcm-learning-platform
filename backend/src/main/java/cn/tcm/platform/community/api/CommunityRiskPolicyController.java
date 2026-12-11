package cn.tcm.platform.community.api;

import cn.tcm.platform.common.ApiResponse;
import cn.tcm.platform.community.application.CommunityRiskPolicyService;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import java.security.Principal;
import static cn.tcm.platform.content.ContentSupport.id;

@RestController @RequestMapping("/api/v1/admin/community")
public class CommunityRiskPolicyController {
 private final CommunityRiskPolicyService policies;
 public CommunityRiskPolicyController(CommunityRiskPolicyService policies){this.policies=policies;}
 public record CreateInput(@NotNull JsonNode config,@NotBlank @Size(max=1000) String reason){}
 public record ActivateInput(@NotBlank String policyId,@NotNull @Min(0) Integer lockVersion,@NotBlank @Size(max=1000) String reason){}
 public record PreviewInput(@NotBlank @Pattern(regexp="POST|COMMENT|ARTICLE|SECTION_APPLICATION") String targetKind,@Size(max=1000) String title,@NotNull @Size(max=1000000) String body){}
 @GetMapping("/governance-policies") public ApiResponse<?> list(Principal actor,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int pageSize){return ApiResponse.ok(policies.list(id(actor.getName()),page,pageSize));}
 @GetMapping("/governance-policies/{policyId}") public ApiResponse<?> get(Principal actor,@PathVariable String policyId){return ApiResponse.ok(policies.get(id(actor.getName()),id(policyId)));}
 @PostMapping("/governance-policies") @ResponseStatus(HttpStatus.CREATED) public ApiResponse<?> create(Principal actor,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody CreateInput input){return ApiResponse.ok(policies.create(id(actor.getName()),key,input.config(),input.reason()));}
 @GetMapping("/governance-policy-head") public ApiResponse<?> head(Principal actor){return ApiResponse.ok(policies.head(id(actor.getName())));}
 @PutMapping("/governance-policy-head") public ApiResponse<?> activate(Principal actor,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody ActivateInput input){return ApiResponse.ok(policies.activate(id(actor.getName()),key,id(input.policyId()),input.lockVersion(),input.reason()));}
 @PostMapping("/governance-policies/{policyId}/preview") public ApiResponse<?> preview(Principal actor,@PathVariable String policyId,@Valid @RequestBody PreviewInput input){return ApiResponse.ok(policies.preview(id(actor.getName()),id(policyId),input.targetKind(),input.title(),input.body()));}
}
