package cn.tcm.platform.qa.api;

import cn.tcm.platform.common.*;
import cn.tcm.platform.qa.application.FormulaRecognition;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;
import java.util.ArrayList;

@RestController
@RequestMapping("/api/v1/qa/formulas")
public class FormulaRecognitionController {
    private final FormulaRecognition service;
    public FormulaRecognitionController(FormulaRecognition service){this.service=service;}
    private String text(JsonNode body,int count){
        if(!body.isObject()||body.size()!=count||!body.path("text").isTextual())throw ApiException.invalid("药材输入格式无效");
        return body.get("text").textValue();
    }
    @PostMapping("/parse")
    public ApiResponse<?> parse(Principal p,@RequestBody JsonNode body){
        return ApiResponse.ok(service.parse(Long.parseLong(p.getName()),text(body,1)));
    }
    @PostMapping("/match")
    public ApiResponse<?> match(Principal p,@RequestBody JsonNode body){
        String input=text(body,3);
        var choices=body.path("revisionIds");
        if(!body.path("fingerprint").isTextual()||!body.get("fingerprint").textValue().matches("[0-9a-f]{64}")
            ||!choices.isArray()||choices.size()>100)throw ApiException.invalid("确认格式无效");
        var ids=new ArrayList<String>();
        for(var id:choices){
            if(!id.isTextual()||!id.textValue().matches("[1-9][0-9]{0,18}"))throw ApiException.invalid("请提供有效药材版本");
            ids.add(id.textValue());
        }
        return ApiResponse.ok(service.match(Long.parseLong(p.getName()),input,body.get("fingerprint").textValue(),ids));
    }
}
