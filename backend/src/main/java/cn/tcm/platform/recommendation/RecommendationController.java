package cn.tcm.platform.recommendation;

import cn.tcm.platform.common.ApiResponse;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;
import java.util.UUID;
import static cn.tcm.platform.content.ContentSupport.id;
import static cn.tcm.platform.recommendation.HomeRecommendations.Action;

@RestController
@RequestMapping("/api/v1")
public class RecommendationController {
    private final HomeRecommendations service;
    public RecommendationController(HomeRecommendations service) { this.service=service; }
    public record Request(UUID requestKey) {}
    public record Target(String resourceId) {}
    private long actor(Principal principal) { return Long.parseLong(principal.getName()); }

    @PostMapping("/recommendations")
    public ApiResponse<?> discover(Principal principal,@RequestBody Request input) {
        return ApiResponse.ok(service.discover(actor(principal),input.requestKey()));
    }
    @GetMapping("/recommendations/history")
    public ApiResponse<?> history(Principal principal,@RequestParam(defaultValue="1") int page) {
        return ApiResponse.ok(service.history(actor(principal),page));
    }
    @GetMapping("/recommendations/metrics")
    public ApiResponse<?> metrics(Principal principal) { return ApiResponse.ok(service.metrics(actor(principal))); }

    @PostMapping("/recommendation-items/{item}/exposures")
    public ApiResponse<?> expose(Principal principal,@PathVariable long item,@RequestBody Target target) {
        return act(principal,item,target,Action.EXPOSE);
    }
    @PostMapping("/recommendation-items/{item}/clicks")
    public ApiResponse<?> click(Principal principal,@PathVariable long item,@RequestBody Target target) {
        return act(principal,item,target,Action.CLICK);
    }
    @PostMapping("/recommendation-items/{item}/feedback")
    public ApiResponse<?> hide(Principal principal,@PathVariable long item,@RequestBody Target target) {
        return act(principal,item,target,Action.HIDE);
    }
    @DeleteMapping("/recommendation-items/{item}/feedback")
    public ApiResponse<?> undo(Principal principal,@PathVariable long item,@RequestBody Target target) {
        return act(principal,item,target,Action.UNDO);
    }
    private ApiResponse<?> act(Principal principal,long item,Target target,Action action) {
        service.act(actor(principal),item,id(target.resourceId()),action);
        return ApiResponse.ok(null);
    }
}
