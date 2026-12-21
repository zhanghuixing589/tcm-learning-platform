package cn.tcm.platform.messaging.api;

import cn.tcm.platform.common.ApiResponse;
import cn.tcm.platform.messaging.application.DirectMessageService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import static cn.tcm.platform.content.ContentSupport.id;
import static cn.tcm.platform.messaging.application.DirectMessageTypes.*;

@RestController
@RequestMapping("/api/v1/me")
@ConditionalOnProperty(name="tcm.messaging.enabled", havingValue="true")
public class DirectMessageController {
    private final DirectMessageService service;

    public DirectMessageController(DirectMessageService service) { this.service = service; }

    public record Open(String peerId) {}
    public record ScopeChange(Scope dmScope, Long lockVersion) {}

    @GetMapping("/conversations")
    public ApiResponse<?> recent(Principal principal, @RequestParam(defaultValue="1") int page,
                                 @RequestParam(defaultValue="30") int pageSize) {
        return ApiResponse.ok(service.recent(id(principal.getName()),page,pageSize));
    }

    @PostMapping("/conversations")
    public ApiResponse<?> open(Principal principal, @RequestHeader("Idempotency-Key") String key, @RequestBody Open input) {
        return ApiResponse.ok(service.open(id(principal.getName()),id(input.peerId()),key));
    }

    @GetMapping("/conversations/{conversationId}/messages")
    public ApiResponse<?> messages(Principal principal, @PathVariable long conversationId,
                                  @RequestParam(required=false) Long beforeSeq, @RequestParam(defaultValue="30") int limit) {
        return ApiResponse.ok(service.history(id(principal.getName()),conversationId,beforeSeq,limit));
    }

    @PostMapping("/conversations/{conversationId}/messages")
    public ApiResponse<?> send(Principal principal, @PathVariable long conversationId,
                              @RequestHeader("Idempotency-Key") String key, @RequestBody Send input) {
        return ApiResponse.ok(service.send(id(principal.getName()),conversationId,key,input));
    }

    @GetMapping("/message-requests")
    public ApiResponse<?> requests(Principal principal, @RequestParam(defaultValue="PENDING") String status,
                                    @RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int pageSize) {
        return ApiResponse.ok(service.requests(id(principal.getName()),status,page,pageSize));
    }

    @PostMapping("/message-requests/{requestId}/accept")
    public ApiResponse<?> accept(Principal principal,@PathVariable long requestId,@RequestBody Decision input,
                                @RequestHeader("Idempotency-Key") String key) {
        return ApiResponse.ok(service.decide(id(principal.getName()),requestId,key,input,true));
    }

    @PostMapping("/message-requests/{requestId}/reject")
    public ApiResponse<?> reject(Principal principal,@PathVariable long requestId,@RequestBody Decision input,
                                @RequestHeader("Idempotency-Key") String key) {
        return ApiResponse.ok(service.decide(id(principal.getName()),requestId,key,input,false));
    }

    @GetMapping("/blocks")
    public ApiResponse<?> blocks(Principal principal) {
        return ApiResponse.ok(service.blocks(id(principal.getName())));
    }

    @PutMapping("/blocks/{peer}")
    public ApiResponse<?> block(Principal principal,@PathVariable long peer) {
        service.block(id(principal.getName()),peer,true);
        return ApiResponse.ok(true);
    }

    @DeleteMapping("/blocks/{peer}")
    public ApiResponse<?> unblock(Principal principal,@PathVariable long peer) {
        service.block(id(principal.getName()),peer,false);
        return ApiResponse.ok(false);
    }

    @GetMapping("/message-settings")
    public ApiResponse<?> settings(Principal principal) {
        return ApiResponse.ok(service.settings(id(principal.getName())));
    }

    @PutMapping("/message-settings")
    public ApiResponse<?> change(Principal principal,@RequestBody ScopeChange input) {
        return ApiResponse.ok(service.changeScope(id(principal.getName()),input.dmScope(),input.lockVersion()));
    }
}
