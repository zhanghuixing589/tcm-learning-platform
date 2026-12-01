package cn.tcm.platform.community.api;

import cn.tcm.platform.common.ApiResponse;
import cn.tcm.platform.community.application.CommunityTopicService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;
import static cn.tcm.platform.community.api.CommunityController.actor;
import static cn.tcm.platform.content.ContentSupport.id;

@RestController @RequestMapping("/api/v1")
public class CommunityTopicController {
 public record TopicInput(@NotBlank String name,@NotBlank String kind,@Size(max=2000) String description,@NotNull @Min(0) @Max(100000) Integer sortOrder,@NotNull Boolean active,@Min(0) Integer lockVersion){}
 private final CommunityTopicService topics;
 public CommunityTopicController(CommunityTopicService topics){this.topics=topics;}
 @GetMapping("/community/purposes") public ApiResponse<?> purposes(Principal principal){actor(principal);return ApiResponse.ok(topics.purposes());}
 @GetMapping("/community/topics") public ApiResponse<?> list(Principal principal,@RequestParam(defaultValue="1")int page,@RequestParam(defaultValue="20")int pageSize,@RequestParam(required=false)String q,@RequestParam(required=false)String kind){return ApiResponse.ok(topics.list(actor(principal),false,page,pageSize,q,kind));}
 @GetMapping("/community/topics/{topicId}") public ApiResponse<?> detail(Principal principal,@PathVariable String topicId){actor(principal);return ApiResponse.ok(topics.detail(id(topicId)));}
 @GetMapping("/community/topics/{topicId}/summary") public ApiResponse<?> summary(Principal principal,@PathVariable String topicId){actor(principal);return ApiResponse.ok(topics.summary(id(topicId)));}
 @GetMapping("/admin/community/topics") public ApiResponse<?> adminList(Principal principal,@RequestParam(defaultValue="1")int page,@RequestParam(defaultValue="20")int pageSize,@RequestParam(required=false)String q,@RequestParam(required=false)String kind){return ApiResponse.ok(topics.list(actor(principal),true,page,pageSize,q,kind));}
 @PostMapping("/admin/community/topics") @ResponseStatus(HttpStatus.CREATED) public ApiResponse<?> create(Principal principal,@Valid @RequestBody TopicInput input){return ApiResponse.ok(topics.create(actor(principal),input));}
 @PatchMapping("/admin/community/topics/{topicId}") public ApiResponse<?> update(Principal principal,@PathVariable String topicId,@Valid @RequestBody TopicInput input){return ApiResponse.ok(topics.update(actor(principal),id(topicId),input));}
}
