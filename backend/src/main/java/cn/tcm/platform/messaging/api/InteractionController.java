package cn.tcm.platform.messaging.api;

import cn.tcm.platform.common.ApiResponse;
import cn.tcm.platform.messaging.application.Interactions;
import java.security.Principal;
import org.springframework.web.bind.annotation.*;
import static cn.tcm.platform.content.ContentSupport.id;

@RestController
@RequestMapping("/api/v1")
public class InteractionController {
    private final Interactions service;
    public InteractionController(Interactions service){this.service=service;}

    @GetMapping("/me/mentions")
    public ApiResponse<?> candidates(Principal p,@RequestParam(defaultValue="") String q){
        return ApiResponse.ok(service.candidates(id(p.getName()),q));
    }
    @GetMapping("/me/mentions/{type}/{revision}")
    public ApiResponse<?> draft(Principal p,@PathVariable String type,@PathVariable String revision){
        return ApiResponse.ok(service.draft(id(p.getName()),type,id(revision)));
    }
    @PutMapping("/comments/{comment}/like")
    public ApiResponse<?> like(Principal p,@PathVariable String comment){
        return ApiResponse.ok(service.like(id(p.getName()),id(comment),true));
    }
    @DeleteMapping("/comments/{comment}/like")
    public ApiResponse<?> unlike(Principal p,@PathVariable String comment){
        return ApiResponse.ok(service.like(id(p.getName()),id(comment),false));
    }
    @GetMapping("/me/notifications/preferences")
    public ApiResponse<?> preferences(Principal p){return ApiResponse.ok(service.preferences(id(p.getName())));}
    @PutMapping("/me/notifications/preferences")
    public ApiResponse<?> preferences(Principal p,@RequestBody Interactions.Preferences input){
        return ApiResponse.ok(service.preferences(id(p.getName()),input));
    }
    @PutMapping("/me/notifications/mutes/{resource}")
    public ApiResponse<?> mute(Principal p,@PathVariable String resource){
        return ApiResponse.ok(service.mute(id(p.getName()),id(resource),true));
    }
    @DeleteMapping("/me/notifications/mutes/{resource}")
    public ApiResponse<?> unmute(Principal p,@PathVariable String resource){
        return ApiResponse.ok(service.mute(id(p.getName()),id(resource),false));
    }
}
