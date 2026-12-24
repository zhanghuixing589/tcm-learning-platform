package cn.tcm.platform.messaging.api;

import cn.tcm.platform.common.ApiResponse;
import cn.tcm.platform.messaging.application.MessagePreferences;
import cn.tcm.platform.messaging.application.MessageAlerts;
import cn.tcm.platform.messaging.application.DirectMessageService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.time.LocalDate;
import cn.tcm.platform.messaging.application.ChatActions;
import cn.tcm.platform.messaging.application.ChatImages;
import org.springframework.http.*;
import org.springframework.web.multipart.MultipartFile;
import static cn.tcm.platform.content.ContentSupport.id;
import static cn.tcm.platform.messaging.application.DirectMessageTypes.*;

@RestController
@RequestMapping("/api/v1/me")
@ConditionalOnProperty(name="tcm.messaging.enabled", havingValue="true")
public class DirectMessageController {
    private final DirectMessageService service;

    private final ChatActions actions;
    private final ChatImages images;

    private final MessagePreferences preferences;
    private final MessageAlerts alerts;

    @GetMapping("/messages/alerts/{event}")
    public ApiResponse<?> alert(Principal p,@PathVariable long event){
        return ApiResponse.ok(alerts.hint(id(p.getName()),event));
    }

    public DirectMessageController(MessageAlerts alerts,MessagePreferences preferences,DirectMessageService service,ChatActions actions,ChatImages images) {
        this.service=service;
        this.preferences=preferences;
        this.alerts=alerts;
        this.actions=actions;
        this.images=images;
    }

    @GetMapping("/messages/share-targets")
    public ApiResponse<?> targets(Principal p,@RequestParam(defaultValue="ALL") String source,
            @RequestParam(defaultValue="") String type,@RequestParam(defaultValue="") String q,
            @RequestParam(defaultValue="1") int page) {
        return ApiResponse.ok(service.shares(id(p.getName()),source,type,q,page));
    }

    @GetMapping("/messages/share-recipients")
    public ApiResponse<?> recipients(Principal p,@RequestParam(defaultValue="") String q,
            @RequestParam(defaultValue="1") int page) {
        return ApiResponse.ok(service.recipients(id(p.getName()),q,page));
    }

    @GetMapping("/conversations/{thread}/messages/{message}/share")
    public ApiResponse<?> card(Principal p,@PathVariable long thread,@PathVariable long message) {
        return ApiResponse.ok(service.card(id(p.getName()),thread,message));
    }

    public record Pin(Boolean enabled) {}
    public record Boundary(String throughSeq) {}
    public record Recall(Long lockVersion) {}

    @PutMapping("/conversations/{thread}/pin")
    public ApiResponse<?> pin(Principal p,@PathVariable long thread,@RequestBody Pin body) {
        return ApiResponse.ok(actions.pin(id(p.getName()),thread,body.enabled()));
    }

    @PostMapping("/conversations/{thread}/clear")
    public ApiResponse<?> clear(Principal p,@PathVariable long thread,@RequestBody Boundary body) {
        return ApiResponse.ok(actions.clear(id(p.getName()),thread,body.throughSeq(),false));
    }

    @DeleteMapping("/conversations/{thread}")
    public ApiResponse<?> hide(Principal p,@PathVariable long thread,@RequestParam String throughSeq) {
        return ApiResponse.ok(actions.clear(id(p.getName()),thread,throughSeq,true));
    }

    @DeleteMapping("/messages/{message}")
    public ApiResponse<?> remove(Principal p,@PathVariable long message) {
        return ApiResponse.ok(actions.remove(id(p.getName()),message));
    }

    @PostMapping("/messages/{message}/recall")
    public ApiResponse<?> recall(Principal p,@PathVariable long message,@RequestBody Recall body) {
        return ApiResponse.ok(actions.recall(id(p.getName()),message,body.lockVersion()));
    }

    @GetMapping("/messages/{message}/reedit")
    public ApiResponse<?> reedit(Principal p,@PathVariable long message) {
        return ApiResponse.ok(actions.reedit(id(p.getName()),message));
    }

    @PostMapping("/messages/forward")
    public ApiResponse<?> forward(Principal p,@RequestHeader("Idempotency-Key") String key,@RequestBody Forward body) {
        return ApiResponse.ok(actions.forward(id(p.getName()),key,body));
    }

    @GetMapping("/messages/search")
    public ApiResponse<?> search(Principal p,@RequestParam long conversationId,@RequestParam(defaultValue="") String q,
            @RequestParam(required=false) LocalDate from,@RequestParam(required=false) LocalDate to,
            @RequestParam(defaultValue="") String type,@RequestParam(required=false) Long cursor) {
        return ApiResponse.ok(actions.search(id(p.getName()),conversationId,q,from,to,type,cursor));
    }

    @PostMapping("/messages/attachments")
    public ApiResponse<?> upload(Principal p,@RequestParam MultipartFile file) throws java.security.NoSuchAlgorithmException {
        return ApiResponse.ok(images.upload(id(p.getName()),file));
    }

    @GetMapping("/messages/attachments/{attachment}")
    public ResponseEntity<byte[]> image(Principal p,@PathVariable long attachment) {
        var image=images.load(id(p.getName()),attachment);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("X-Content-Type-Options","nosniff")
                .contentType(MediaType.parseMediaType(image.mime())).body(image.bytes());
    }

    public record Open(String peerId) {}
    @PutMapping("/conversations/{thread}/mute")
    public ApiResponse<?> mute(Principal p,@PathVariable long thread,@RequestBody MessagePreferences.Mute body){
        return ApiResponse.ok(preferences.mute(id(p.getName()),thread,body));
    }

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
                                  @RequestParam(required=false) Long beforeSeq, @RequestParam(defaultValue="30") int limit,
                                  @RequestParam(required=false) Long aroundId) {
        if (aroundId!=null) {
            if (beforeSeq!=null) throw cn.tcm.platform.common.ApiException.invalid("定位与翻页不能同时使用");
            return ApiResponse.ok(actions.around(id(principal.getName()),conversationId,aroundId,limit));
        }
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
        return ApiResponse.ok(preferences.get(id(principal.getName())));
    }

    @PutMapping("/message-settings")
    public ApiResponse<?> change(Principal principal,@RequestBody MessagePreferences.Update input) {
        return ApiResponse.ok(preferences.save(id(principal.getName()),input));
    }
}
