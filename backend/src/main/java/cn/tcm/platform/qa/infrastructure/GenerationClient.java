package cn.tcm.platform.qa.infrastructure;

import com.fasterxml.jackson.databind.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;

@Component
public class GenerationClient {
    private final ObjectMapper json;
    private final String url,token;
    public GenerationClient(ObjectMapper json,@Value("${tcm.ai.base-url}") String url,
                            @Value("${tcm.ai.internal-token}") String token){
        this.json=json;this.url=url.replaceAll("/+$","")+"/internal/v1/generate-stream";this.token=token;
    }
    public record Usage(String model,Integer input,Integer output){}
    public static class Failure extends RuntimeException {
        public Failure(String code){super(code);}
    }
    private Integer tokens(JsonNode n){
        if(n.isMissingNode())return null;
        if(!n.isIntegralNumber()||!n.canConvertToInt()||n.intValue()<0)throw new Failure("INVALID_USAGE");
        return n.intValue();
    }
    public Usage generate(Map<String,Object> body,Consumer<String> delta,Consumer<Runnable> cancel){
        try{
            var conn=(HttpURLConnection)URI.create(url).toURL().openConnection(Proxy.NO_PROXY);
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(5000);conn.setReadTimeout(25000);
            conn.setDoOutput(true);
            conn.setRequestProperty("X-Internal-Token",token);
            conn.setRequestProperty("Content-Type","application/json");
            byte[] payload=json.writeValueAsBytes(body);
            conn.setFixedLengthStreamingMode(payload.length);
            cancel.accept(conn::disconnect);
            try{
                try(var out=conn.getOutputStream()){out.write(payload);}
                if(conn.getResponseCode()!=200)throw new Failure("GENERATION_UNAVAILABLE");
                try(var in=new BufferedReader(new InputStreamReader(conn.getInputStream(),StandardCharsets.UTF_8))){
                    int size=0;
                    for(String line;(line=in.readLine())!=null;){
                        if((size+=line.length()+1)>4_000_000)throw new Failure("STREAM_LIMIT");
                        if(line.isBlank())continue;
                        if(!line.startsWith("data:"))break;
                        var event=json.readTree(line.substring(5));
                        if(!body.get("runId").equals(event.path("runId").textValue()))break;
                        switch(event.path("event").asText()){
                            case "delta" -> {
                                if(!event.path("text").isTextual())throw new Failure("INVALID_DELTA");
                                delta.accept(event.get("text").textValue());
                            }
                            case "done" -> {
                                var u=event.path("usage");
                                String model=event.path("model").textValue();
                                if(model==null||model.isBlank()||model.length()>100||!(u.isNull()||u.isObject()))
                                    throw new Failure("INVALID_RESPONSE");
                                return new Usage(model,tokens(u.path("prompt_tokens")),tokens(u.path("completion_tokens")));
                            }
                            case "error" -> {
                                String code=event.path("code").asText();
                                throw new Failure(code.matches("(UPSTREAM|MODEL|GENERATION)_[A-Z_]{1,50}")?code:"GENERATION_FAILED");
                            }
                            default -> throw new Failure("INVALID_RESPONSE");
                        }
                    }
                    throw new Failure("STREAM_TRUNCATED");
                }
            }finally{conn.disconnect();}
        }catch(SocketTimeoutException ex){throw new Failure("UPSTREAM_TIMEOUT");}
        catch(IOException ex){throw new Failure("GENERATION_UNAVAILABLE");}
    }
}
