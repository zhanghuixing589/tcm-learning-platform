package cn.tcm.platform.messaging.api;

import cn.tcm.platform.common.*;
import cn.tcm.platform.messaging.application.*;
import cn.tcm.platform.messaging.application.MessageCases.Command;
import com.fasterxml.jackson.databind.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.id;

@RestController
@ConditionalOnProperty(name="tcm.messaging.enabled",havingValue="true")
@RequestMapping("/api/v1")
public class MessageCaseController {
    private final CaseAccess access;
    private final MessageCases cases;
    private final ObjectReader reader;
    public MessageCaseController(CaseAccess access,MessageCases cases,ObjectMapper json){
        this.access=access;this.cases=cases;
        reader=json.readerFor(Command.class).with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }

    @GetMapping({"/me/{scope:message-reports|message-penalties}","/me/{scope:message-reports|message-penalties}/{key}",
        "/messaging/governance/{scope:cases}","/messaging/governance/{scope:cases}/{key}"})
    public ApiResponse<?> query(Principal p,@PathVariable String scope,@PathVariable(required=false) String key,
                                @RequestParam Map<String,String> filters,@RequestParam(defaultValue="1") int page){
        return ApiResponse.ok(access.query(id(p.getName()),scope,key==null?null:id(key),filters,page));
    }

    @GetMapping("/messaging/governance/cases/{key}/evidence/{evidence}")
    public org.springframework.http.ResponseEntity<?> evidence(Principal p,@PathVariable String key,@PathVariable String evidence){
        return org.springframework.http.ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore())
            .body(ApiResponse.ok(access.evidence(id(p.getName()),id(key),id(evidence))));
    }

    @PostMapping({"/me/message-reports","/me/message-reports/{key}/{action:supplements}",
        "/me/message-penalties/{key}/{action:appeals|late-intakes}",
        "/messaging/governance/cases/{key}/{action:claim|accept|reject|duplicate|recuse|refer|request-evidence|limit|decide|approve|decline-major|admit|decline|uphold|dismiss|adjust|revoke}"})
    public ApiResponse<?> command(Principal p,@PathVariable(required=false) String key,@PathVariable(required=false) String action,
                                  @RequestHeader("Idempotency-Key") String request,@RequestBody JsonNode body){
        Command cmd;
        try{cmd=reader.readValue(body);}
        catch(java.io.IOException bad){throw ApiException.invalid("案件字段无效");}
        return ApiResponse.ok(cases.execute(id(p.getName()),key==null?null:id(key),action==null?"report":action,request,cmd));
    }
}
