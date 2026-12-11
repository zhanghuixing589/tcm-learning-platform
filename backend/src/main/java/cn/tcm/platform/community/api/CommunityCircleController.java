package cn.tcm.platform.community.api;

import cn.tcm.platform.common.ApiResponse;
import cn.tcm.platform.community.application.*;
import cn.tcm.platform.community.infrastructure.CommunityCircleRepository;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;
import static cn.tcm.platform.community.api.CommunityController.*;
import static cn.tcm.platform.content.ContentSupport.id;

@RestController @RequestMapping("/api/v1")
public class CommunityCircleController {
 private final CommunityCircleRepository repo;private final CommunityCircleService circles;private final CommunityCircleApplications apps;private final CommunityCirclePolicies policies;private final CommunityPostService posts;private final CommunityCirclePins pins;
 public CommunityCircleController(CommunityCircleRepository repo,CommunityCircleService circles,CommunityCircleApplications apps,CommunityCirclePolicies policies,CommunityPostService posts,CommunityCirclePins pins){this.repo=repo;this.circles=circles;this.apps=apps;this.policies=policies;this.posts=posts;this.pins=pins;}
 public record Version(Integer lockVersion){}public record Pin(Integer lockVersion,Boolean pinned){}
 @GetMapping("/me/community/circle-eligibility") public ApiResponse<?> eligibility(Principal p){return ApiResponse.ok(circles.eligibility(actor(p)));}
 @GetMapping("/community/circles") public ApiResponse<?> list(Principal p,@RequestParam(defaultValue="") String q,@RequestParam(defaultValue="false") boolean mine,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int pageSize){return ApiResponse.ok(repo.list(actor(p),q,mine,page,pageSize));}
 @GetMapping("/community/circles/{circle}") public ApiResponse<?> detail(Principal p,@PathVariable String circle){return ApiResponse.ok(repo.detail(actor(p),id(circle)));}
 @GetMapping("/governance/circles/{circle}/evaluations") public ApiResponse<?> evaluations(Principal p,@PathVariable String circle,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int pageSize){return ApiResponse.ok(repo.evaluations(actor(p),id(circle),page,pageSize));}
 @GetMapping("/community/circles/{circle}/posts") public ApiResponse<?> posts(Principal p,@PathVariable String circle,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int pageSize,@RequestParam(required=false) String q,@RequestParam(required=false) String sectionId,@RequestParam(required=false) String topicId,@RequestParam(defaultValue="NEWEST") String sort){return ApiResponse.ok(posts.listInCircle(actor(p),id(circle),optionalId(sectionId),optionalId(topicId),q,sort,page,pageSize));}
 @PostMapping("/community/circle-applications") @ResponseStatus(HttpStatus.CREATED) public ApiResponse<?> apply(Principal p,@RequestHeader("Idempotency-Key") String key,@RequestBody CommunityCircleApplications.Input in){return ApiResponse.ok(apps.submit(actor(p),key,null,in));}
 @PatchMapping("/community/circles/{circle}/profile") @ResponseStatus(HttpStatus.CREATED) public ApiResponse<?> profile(Principal p,@PathVariable String circle,@RequestHeader("Idempotency-Key") String key,@RequestBody CommunityCircleApplications.Input in){return ApiResponse.ok(apps.submit(actor(p),key,id(circle),in));}
 @GetMapping("/me/community/circle-applications") public ApiResponse<?> own(Principal p,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int pageSize){return ApiResponse.ok(repo.applications(actor(p),false,page,pageSize));}
 @GetMapping("/me/community/circle-applications/{application}") public ApiResponse<?> own(Principal p,@PathVariable String application){return ApiResponse.ok(repo.application(actor(p),id(application),false));}
 @GetMapping("/governance/circle-applications") public ApiResponse<?> queue(Principal p,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int pageSize){return ApiResponse.ok(repo.applications(actor(p),true,page,pageSize));}
 @GetMapping("/governance/circle-applications/{application}") public ApiResponse<?> queue(Principal p,@PathVariable String application){return ApiResponse.ok(repo.application(actor(p),id(application),true));}
 @PostMapping("/governance/circle-applications/{application}/decisions") public ApiResponse<?> decide(Principal p,@PathVariable String application,@RequestHeader("Idempotency-Key") String key,@RequestBody CommunityCircleApplications.Decision in){return ApiResponse.ok(apps.decide(actor(p),id(application),key,in));}
 @PostMapping("/community/circle-applications/{application}/withdraw") public ApiResponse<?> withdraw(Principal p,@PathVariable String application,@RequestHeader("Idempotency-Key") String key,@RequestBody Version in){return ApiResponse.ok(apps.withdraw(actor(p),id(application),key,in.lockVersion()));}
 @PutMapping("/community/circles/{circle}/membership") public ApiResponse<?> join(Principal p,@PathVariable String circle){return ApiResponse.ok(circles.membership(actor(p),id(circle),true));}
 @DeleteMapping("/community/circles/{circle}/membership") public ApiResponse<?> leave(Principal p,@PathVariable String circle){return ApiResponse.ok(circles.membership(actor(p),id(circle),false));}
 @PutMapping("/community/circles/{circle}/posts/{post}/pin") public ApiResponse<?> pin(Principal p,@PathVariable String circle,@PathVariable String post,@RequestBody Pin in){if(in.lockVersion()==null||in.lockVersion()<0||in.pinned()==null)throw cn.tcm.platform.common.ApiException.invalid("请提供当前置顶版本和状态");return ApiResponse.ok(pins.pin(actor(p),id(circle),id(post),in.lockVersion(),in.pinned()));}
 @GetMapping("/admin/community/circle-policies") public ApiResponse<?> policies(Principal p){return ApiResponse.ok(policies.list(actor(p)));}
 @PostMapping("/admin/community/circle-policies") @ResponseStatus(HttpStatus.CREATED) public ApiResponse<?> policy(Principal p,@RequestHeader("Idempotency-Key") String key,@RequestBody CommunityCirclePolicies.Input in){return ApiResponse.ok(policies.create(actor(p),key,in));}
 @PostMapping("/admin/community/circle-policies/{policy}/activate") public ApiResponse<?> activate(Principal p,@PathVariable String policy,@RequestHeader("Idempotency-Key") String key,@RequestBody CommunityCirclePolicies.Activation in){return ApiResponse.ok(policies.activate(actor(p),id(policy),key,in));}
}
