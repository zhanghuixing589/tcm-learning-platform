package cn.tcm.platform.operations;

import cn.tcm.platform.common.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.Map;

@RestController
public class CapabilitiesController {
    @org.springframework.beans.factory.annotation.Value("${tcm.messaging.enabled:false}")
    private boolean directMessages;

    @GetMapping("/api/v1/capabilities")
    public ApiResponse<?> capabilities() {
        return ApiResponse.ok(Map.of("identity",true,"directMessages",directMessages,"qa",Map.of("available",true,"code","OK","sessionApi",true,
                "message","可使用知识问答，生成依赖以实际请求为准")));
    }
}
