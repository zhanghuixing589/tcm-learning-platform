package cn.tcm.platform.qa.infrastructure;

import cn.tcm.platform.qa.domain.RagContracts;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.List;

@Component
public class RetrievalClient {
    public record Binding(String artifactId,String storageKey){}
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
        .followRedirects(HttpClient.Redirect.NEVER).build();
    private final ObjectMapper json;
    private final String endpoint,token;
    public RetrievalClient(ObjectMapper json,@Value("${tcm.ai.base-url}") String url,
                           @Value("${tcm.ai.internal-token}") String token){
        this.json=json;this.endpoint=url.replaceAll("/+$","")+"/internal/v1/retrieve";this.token=token;
    }
    public RagContracts.RetrievalResult fetch(RagContracts.Retrieval request,List<Binding> bindings){
        ObjectNode body=json.valueToTree(request);
        RagContracts.retrieve(body);
        body.set("bindings",json.valueToTree(bindings));
        try{
            var call=HttpRequest.newBuilder(URI.create(endpoint)).timeout(Duration.ofSeconds(45))
                .header("X-Internal-Token",token).header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(body))).build();
            var response=http.send(call,HttpResponse.BodyHandlers.ofByteArray());
            if(response.statusCode()!=200||response.body().length>2*1024*1024)throw new IllegalStateException("RETRIEVAL_UNAVAILABLE");
            var envelope=json.readTree(response.body());
            if(!"OK".equals(envelope.path("code").asText()))throw new IllegalStateException("INVALID_RESPONSE");
            var result=RagContracts.retrieveResult(envelope.path("data"));
            if(!request.generation().equals(result.generation())||!request.configHash().equals(result.configHash())
                ||result.hits().size()>request.topK())throw new IllegalStateException("CONTEXT_CHANGED");
            return result;
        }catch(InterruptedException e){
            Thread.currentThread().interrupt();throw new IllegalStateException("RETRIEVAL_INTERRUPTED");
        }catch(java.io.IOException e){throw new IllegalStateException("RETRIEVAL_UNAVAILABLE");}
    }
}
