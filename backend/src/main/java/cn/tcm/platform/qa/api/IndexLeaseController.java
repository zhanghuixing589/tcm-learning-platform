package cn.tcm.platform.qa.api;

import cn.tcm.platform.common.ApiResponse;
import cn.tcm.platform.qa.application.IndexLeaseValidation;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.web.bind.annotation.*;

@RestController
public class IndexLeaseController {
    private final IndexLeaseValidation validation;
    public IndexLeaseController(IndexLeaseValidation validation){this.validation=validation;}
    @PostMapping("/internal/v1/index-jobs/{id}/validate")
    public ApiResponse<JsonNode> validate(@PathVariable long id,@RequestHeader("X-Job-Run-Token") String token,@RequestBody JsonNode body){try{return ApiResponse.ok(validation.validate(id,token,body));}catch(IllegalArgumentException e){throw cn.tcm.platform.common.ApiException.invalid("Invalid index validation request");}}
}
