package cn.tcm.platform.community.api;

import jakarta.validation.constraints.*;

public final class CommunityWorkflowDtos {
 private CommunityWorkflowDtos() {}
 public record DecisionInput(@NotNull @Min(0) Integer lockVersion,@NotBlank @Pattern(regexp="HIDE|DISMISS_REPORT") String action,
  @NotBlank @Pattern(regexp="VERSION|RESOURCE|NONE") String scope,@NotBlank @Pattern(regexp="ORDINARY") String riskAssessment,
  @NotBlank @Size(max=2000) String riskReason,@NotBlank @Pattern(regexp="[A-Z0-9_]{1,40}") String reasonCode,
  @NotBlank @Size(max=500) String publicSummary,@NotBlank @Size(max=5000) String reasonText,
  @NotBlank @Size(max=2000) String policyBasis,@NotNull Boolean conflictFree) {}
 public record RequestInput(@NotNull @Min(0) Integer lockVersion,@NotBlank String decisionId,
  @NotBlank @Size(max=5000) String reason,@Size(max=5000) String evidence) {}
 public record ReviewInput(@NotNull @Min(0) Integer caseLockVersion,@NotNull @Min(0) Integer lockVersion,
  @NotBlank @Pattern(regexp="UPHELD|REVOKED|ADJUSTED") String outcome,String adjustedAction,String adjustedScope,
  @NotBlank @Size(max=500) String publicSummary,@NotBlank @Size(max=5000) String reasonText,
  @NotBlank @Size(max=2000) String policyBasis,@NotBlank @Size(max=2000) String riskReason,
  @NotBlank @Pattern(regexp="ORIGINAL_CONFIRMED|ORIGINAL_ERROR|NEW_EVIDENCE|POLICY_CHANGE") String basisCategory,
  @NotNull Boolean conflictFree) {}
 public record IntakeReviewInput(@NotNull @Min(0) Integer caseLockVersion,@NotNull @Min(0) Integer lockVersion,
  @NotBlank @Pattern(regexp="ACCEPTED|REJECTED") String outcome,@NotBlank @Size(max=500) String publicSummary,
  @NotBlank @Size(max=5000) String reasonText,@NotNull Boolean conflictFree) {}
 public record CorrectionReviewInput(@NotNull @Min(0) Integer caseLockVersion,@NotNull @Min(0) Integer lockVersion,
  @NotBlank @Pattern(regexp="REOPEN|REJECTED") String outcome,@NotBlank @Size(max=500) String publicSummary,
  @NotBlank @Size(max=5000) String reasonText,@NotNull Boolean conflictFree) {}
 public record ReferralInput(@NotNull @Min(0) Integer lockVersion,@NotBlank @Pattern(regexp="PROFESSIONAL_REQUIRED|HIGH_SENSITIVITY") String riskAssessment,
  @NotBlank @Size(max=2000) String reason) {}
 public record RecusalInput(@NotNull @Min(0) Integer lockVersion,@NotBlank @Size(max=2000) String reason) {}
}
