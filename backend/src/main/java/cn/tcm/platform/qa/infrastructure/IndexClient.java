package cn.tcm.platform.qa.infrastructure;

import cn.tcm.platform.qa.domain.IndexManifest;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;

@Component
public class IndexClient {
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).followRedirects(HttpClient.Redirect.NEVER).build();
    private final String base,secret;
    private final ObjectMapper json;
    public IndexClient(@Value("${tcm.ai.base-url}") String base,@Value("${tcm.ai.internal-token}") String secret,ObjectMapper json){
        this.base=base.replaceAll("/+$","")+"/internal/v2/indexes/";this.secret=secret;this.json=json;
    }
    public JsonNode config(){
        ObjectNode data=call("config",null,null).deepCopy();
        if(!data.path("configured").asBoolean())throw new IllegalStateException("INDEX_UNCONFIGURED");
        data.remove("configured");String hash=data.remove("configHash").asText();
        if(!hash.equals(IndexManifest.hash(data)))throw new IllegalStateException("INDEX_CONFIGURATION_INVALID");
        return data;
    }
    public JsonNode call(String operation,JsonNode body,String token){
        if(!operation.matches("config|seal|remove|upsert"))throw new IllegalArgumentException();
        try{
            var builder=HttpRequest.newBuilder(URI.create(base+operation)).timeout(Duration.ofSeconds(body==null?5:240))
                .header("X-Internal-Token",secret);
            if(body!=null)builder.header("X-Job-Run-Token",token).header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofString(IndexManifest.canonical(body)));
            var response=http.send(builder.build(),HttpResponse.BodyHandlers.ofByteArray());
            if(response.statusCode()!=200||response.body().length>65536)throw new IllegalStateException("INDEX_REQUEST_FAILED");
            var envelope=json.readTree(response.body());
            if(!"OK".equals(envelope.path("code").asText())||!envelope.path("data").isObject())throw new IllegalStateException("INDEX_RESPONSE_INVALID");
            return envelope.get("data");
        }catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException("INDEX_INTERRUPTED");}
        catch(java.io.IOException e){throw new IllegalStateException("INDEX_UNAVAILABLE");}
    }
}
