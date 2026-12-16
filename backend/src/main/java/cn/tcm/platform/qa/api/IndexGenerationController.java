package cn.tcm.platform.qa.api;

import cn.tcm.platform.common.ApiResponse;
import cn.tcm.platform.qa.application.IndexGenerationService;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;

@RestController
@RequestMapping("/api/v1/admin/rag/generations")
public class IndexGenerationController {
    private final IndexGenerationService service;
    public IndexGenerationController(IndexGenerationService service){this.service=service;}
    @GetMapping public ApiResponse<?> list(Principal p,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int pageSize){
        return ApiResponse.ok(service.list(Long.parseLong(p.getName()),page,pageSize));
    }
    @GetMapping("/{id}") public ApiResponse<?> detail(Principal p,@PathVariable long id){
        return ApiResponse.ok(service.detail(Long.parseLong(p.getName()),id));
    }
    @PostMapping public ApiResponse<?> create(Principal p,@RequestBody JsonNode input){
        return ApiResponse.ok(service.change(Long.parseLong(p.getName()),"CREATE",0,input));
    }
    @PostMapping("/{id}/activation-checks") @ResponseStatus(org.springframework.http.HttpStatus.ACCEPTED)
    public ApiResponse<?> check(Principal p,@PathVariable long id,@RequestBody JsonNode input){
        return ApiResponse.ok(service.change(Long.parseLong(p.getName()),"CHECK",id,input));
    }
    @PostMapping("/{id}/activations") public ApiResponse<?> activate(Principal p,@PathVariable long id,@RequestBody JsonNode input){
        return ApiResponse.ok(service.change(Long.parseLong(p.getName()),"ACTIVATE",id,input));
    }
}
