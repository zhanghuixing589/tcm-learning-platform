package cn.tcm.platform.community.api;

import cn.tcm.platform.common.ApiResponse;
import cn.tcm.platform.community.application.CommunityReportService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import java.security.Principal;
import static cn.tcm.platform.content.ContentSupport.id;

@RestController @RequestMapping("/api/v1")
public class CommunityReportController {
 private final CommunityReportService reports;
 public CommunityReportController(CommunityReportService reports){this.reports=reports;}
 @PostMapping("/community/reports") @ResponseStatus(HttpStatus.CREATED)
 public ApiResponse<?> receive(Principal actor,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody CommunityReportDtos.ReportInput input){return ApiResponse.ok(reports.receive(id(actor.getName()),key,input));}
 @GetMapping("/me/community/reports")
 public ApiResponse<?> mine(Principal actor,@RequestParam(required=false) String status,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int pageSize){return ApiResponse.ok(reports.mine(id(actor.getName()),status,page,pageSize));}
 @GetMapping("/me/community/reports/{reportId}")
 public ApiResponse<?> own(Principal actor,@PathVariable String reportId){return ApiResponse.ok(reports.own(id(actor.getName()),id(reportId)));}
}
