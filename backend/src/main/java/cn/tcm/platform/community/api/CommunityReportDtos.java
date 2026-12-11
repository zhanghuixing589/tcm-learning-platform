package cn.tcm.platform.community.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class CommunityReportDtos {
 private CommunityReportDtos() {}
 public record ReportInput(
  @NotBlank @Pattern(regexp="RESOURCE|COMMENT") String targetKind,
  @NotBlank String targetId,
  @NotBlank String observedRevisionId,
  @NotBlank @Pattern(regexp="[A-Z0-9_]{1,40}") String reasonCode,
  @Size(max=2000) String description) {}
}
