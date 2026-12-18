package cn.tcm.platform.qa.api;

import cn.tcm.platform.common.*;
import cn.tcm.platform.qa.application.*;
import com.fasterxml.jackson.databind.*;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;
import java.io.*;
import java.util.Map;
import static cn.tcm.platform.content.ContentSupport.id;

@RestController
@RequestMapping("/api/v1/qa")
public class QaController {
    private final QaSessions sessions;
    private final QaGeneration generation;
    private final ObjectMapper json;
    public QaController(QaSessions sessions,QaGeneration generation,ObjectMapper json){
        this.sessions=sessions;this.generation=generation;this.json=json;
    }
    private String field(JsonNode body,String name){
        if(!body.isObject()||body.size()!=1||!body.path(name).isTextual())throw ApiException.invalid("参数无效");
        return body.get(name).textValue();
    }
    @PostMapping("/sessions")
    public ApiResponse<?> create(Principal p,@RequestBody JsonNode body){
        return ApiResponse.ok(Map.of("id",sessions.create(id(p.getName()),field(body,"title"))));
    }
    @GetMapping("/sessions")
    public ApiResponse<?> list(Principal p){return ApiResponse.ok(sessions.list(id(p.getName())));}
    @PostMapping("/sessions/{key}/archive")
    public ApiResponse<?> archive(Principal p,@PathVariable String key){
        sessions.archive(id(p.getName()),id(key));return ApiResponse.ok(true);
    }
    @GetMapping("/sessions/{key}/messages")
    public ApiResponse<?> history(Principal p,@PathVariable String key){
        return ApiResponse.ok(sessions.history(id(p.getName()),id(key)));
    }
    @PostMapping("/sessions/{key}/messages")
    public ApiResponse<?> submit(Principal p,@PathVariable String key,@RequestBody JsonNode body,
            @RequestHeader(value="Idempotency-Key",required=false) String attempt){
        Long revision=null;
        if(body.has("revisionId")){
            revision=id(body.get("revisionId").textValue());
            body=body.deepCopy();
            ((com.fasterxml.jackson.databind.node.ObjectNode)body).remove("revisionId");
        }
        return ApiResponse.ok(sessions.submit(id(p.getName()),id(key),attempt,field(body,"question"),revision));
    }
    @GetMapping("/saved")
    public ApiResponse<?> saved(Principal p){return ApiResponse.ok(generation.saved(id(p.getName())));}
    @PostMapping("/messages/{key}/feedback")
    public ApiResponse<?> rate(Principal p,@PathVariable String key,@RequestBody JsonNode body){
        if(!body.isObject()||!body.path("rating").isTextual()||body.size()!=(body.has("comment")?2:1)
            ||body.has("comment")&&!body.get("comment").isTextual())throw ApiException.invalid("评价参数无效");
        return ApiResponse.ok(generation.rate(id(p.getName()),id(key),body.get("rating").textValue(),body.path("comment").textValue()));
    }
    @PostMapping("/messages/{key}/saved")
    public ApiResponse<?> save(Principal p,@PathVariable String key,@RequestBody JsonNode body){
        if(body.size()!=1||!body.path("saved").isBoolean())throw ApiException.invalid("保存参数无效");
        return ApiResponse.ok(generation.save(id(p.getName()),id(key),body.get("saved").booleanValue()));
    }
    @GetMapping("/messages/{key}")
    public ApiResponse<?> result(Principal p,@PathVariable String key){
        return ApiResponse.ok(generation.result(id(p.getName()),id(key)));
    }
    @PostMapping("/messages/{key}/stop")
    public ApiResponse<?> stop(Principal p,@PathVariable String key){
        return ApiResponse.ok(generation.stop(id(p.getName()),id(key)));
    }
    @GetMapping("/messages/{key}/stream")
    public void stream(Principal p,@PathVariable String key,HttpServletResponse response){
        int[] seq={0};
        response.setHeader("Cache-Control","no-store");
        response.setHeader("X-Accel-Buffering","no");
        generation.stream(id(p.getName()),id(key),(event,value)->{
            try{
                if(seq[0]==0)response.setContentType("text/event-stream;charset=UTF-8");
                String eventId=Integer.toString(++seq[0]);
                String payload=json.writeValueAsString(Map.of("eventId",eventId,"data",value));
                response.getOutputStream().write(("id: "+eventId+"\nevent: "+event+"\ndata: "+payload+"\n\n")
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
                response.flushBuffer();
            }catch(IOException ex){throw new UncheckedIOException(ex);}
        });
    }
}
