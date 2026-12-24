package cn.tcm.platform.messaging.api;

import cn.tcm.platform.common.ApiResponse;
import cn.tcm.platform.messaging.application.*;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;
import static cn.tcm.platform.content.ContentSupport.id;

@RestController
@RequestMapping("/api/v1/admin")
public class MessageOperationsController {
    private final MessageOperations operations;
    private final MessageOperationsQuery queries;
    public MessageOperationsController(MessageOperations operations,MessageOperationsQuery queries){
        this.operations=operations;this.queries=queries;
    }
    static final String PATH="/{family:announcements|notification-templates|message-risk-policies|message-deliveries|message-audits|message-statistics}";
    @GetMapping({PATH,PATH+"/{key}",PATH+"/{key}/{action}"})
    public ApiResponse<?> read(Principal p,@PathVariable String family,@PathVariable(required=false) Long key,
        @PathVariable(required=false) String action,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="7") int days){
        return ApiResponse.ok(queries.query(id(p.getName()),family,key,action,page,days));
    }
    @PostMapping({PATH,PATH+"/{key}/{action}"})
    public ApiResponse<?> write(Principal p,@PathVariable String family,@PathVariable(required=false) Long key,
        @PathVariable(required=false) String action,@RequestBody JsonNode input,@RequestHeader("Idempotency-Key") String token){
        return ApiResponse.ok(operations.command(id(p.getName()),family,key,key==null?"create":action,input,token));
    }
}
