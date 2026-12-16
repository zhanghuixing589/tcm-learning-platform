package cn.tcm.platform.qa.domain;

import com.fasterxml.jackson.annotation.JsonValue;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Strict immutable wire DTOs, independent of v1. These definitions install no HTTP route. */
public final class IndexExecutionContracts {
    private IndexExecutionContracts(){}
    public record Payload(JsonNode value){public Payload{value=value.deepCopy();}@Override @JsonValue public JsonNode value(){return value.deepCopy();}}
    private static final String[] CONTEXT={"contractVersion","jobId","attemptNo","generation","artifactId","channel","configHash","contentHash","factHash"};
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("Invalid index execution payload");}
    private static boolean blank(String text){return text.codePoints().allMatch(c->Character.isWhitespace(c)||Character.isSpaceChar(c)||c==0x85);}
    public static void fields(JsonNode n,String... names){if(n==null||!n.isObject()||n.size()!=names.length)throw invalid();for(String key:names)if(!n.has(key))throw invalid();}
    public static String string(JsonNode n,String key,String pattern){var v=n.get(key);if(v==null||!v.isTextual()||!v.asText().matches(pattern))throw invalid();return v.asText();}
    public static long integer(JsonNode n,String key,long min,long max){var v=n.get(key);if(v==null||!v.isIntegralNumber()||!v.canConvertToLong()||v.longValue()<min||v.longValue()>max)throw invalid();return v.longValue();}
    public static String id(JsonNode n,String key){String v=string(n,key,"[1-9][0-9]{0,18}");try{Long.parseLong(v);}catch(Exception e){throw invalid();}return v;}
    public static String hash(JsonNode n,String key){return string(n,key,"[a-f0-9]{64}");}
    private static void context(JsonNode n,String... extra){
        var names=new ArrayList<>(List.of(CONTEXT));names.addAll(List.of(extra));fields(n,names.toArray(String[]::new));integer(n,"contractVersion",2,2);
        id(n,"jobId");id(n,"artifactId");integer(n,"attemptNo",1,Integer.MAX_VALUE);string(n,"generation","[A-Za-z0-9_-]{1,64}");string(n,"channel","VECTOR|GRAPH");
        for(String k:List.of("configHash","contentHash","factHash"))hash(n,k);IndexManifest.canonical(n);
    }
    private static void batches(JsonNode n,boolean number){long count=integer(n,"batchCount",1,Integer.MAX_VALUE);if(number&&integer(n,"batchNo",1,Integer.MAX_VALUE)>count)throw invalid();}
    public static Payload upsert(JsonNode n){
        context(n,"batchNo","batchCount","batchHash","chunks","facts","nodes");batches(n,true);hash(n,"batchHash");
        if(IndexManifest.canonical(n).getBytes(StandardCharsets.UTF_8).length>2*1024*1024||!IndexManifest.batchHash(n).equals(n.path("batchHash").asText()))throw invalid();
        if(!n.get("chunks").isArray()||!n.get("facts").isArray())throw invalid();
        ObjectNode old=n.deepCopy();old.put("contractVersion",1);old.remove(List.of("factHash","batchNo","batchCount","batchHash"));
        var factKeys=new HashMap<String,JsonNode>();
        for(var f:old.withArray("facts")){String key=string(f,"factKey","[A-Za-z0-9_-]{1,80}");if(factKeys.put(key,f.deepCopy())!=null)throw invalid();((ObjectNode)f).remove("factKey");}
        for(var c:old.withArray("chunks")){
            String kind=string(c,"kind","EVIDENCE|FACT");String quote=string(c,"quoteText","(?s).+");hash(c,"parentQuoteHash");
            if(blank(quote)||blank(c.path("text").asText())||quote.length()>20000||!IndexManifest.textHash(quote).equals(hash(c,"quoteHash")))throw invalid();
            if(kind.equals("EVIDENCE")){if(!c.has("factKey")||!c.get("factKey").isNull()||!quote.equals(c.path("text").asText())||quote.codePointCount(0,quote.length())>800)throw invalid();}
            else {var f=factKeys.get(string(c,"factKey","[A-Za-z0-9_-]{1,80}"));if(f==null||!id(c,"resourceId").equals(id(f,"sourceResourceId"))||!id(c,"revisionId").equals(id(f,"sourceRevisionId"))||!id(c,"evidenceId").equals(id(f,"evidenceId")))throw invalid();}
            ((ObjectNode)c).remove(List.of("kind","quoteText","parentQuoteHash","factKey"));
        }
        RagContracts.upsert(old);for(var node:n.get("nodes")){if(blank(node.path("canonicalName").asText()))throw invalid();for(var alias:node.get("aliases"))if(blank(alias.asText()))throw invalid();}return new Payload(n);
    }
    public static Payload seal(JsonNode n){context(n,"batchCount");batches(n,false);return new Payload(n);}
    public static Payload batchReceipt(JsonNode n){context(n,"batchCount","batchNo","batchHash","actualCount","resultDigest");batches(n,true);hash(n,"batchHash");hash(n,"resultDigest");integer(n,"actualCount",0,Integer.MAX_VALUE);return new Payload(n);}
    public static Payload indexReceipt(JsonNode n){
        context(n,"batchCount","actualCount","counts","resultDigest","model","dimensions");batches(n,false);hash(n,"resultDigest");long total=integer(n,"actualCount",0,Integer.MAX_VALUE);var counts=n.get("counts");
        if(n.path("channel").asText().equals("VECTOR")){
            if(!counts.isObject()||!counts.isEmpty()||blank(string(n,"model","(?s).{1,160}")))throw invalid();integer(n,"dimensions",1,65536);
        } else {
            fields(counts,"knowledgeNodes","evidenceNodes","factNodes","hasEvidenceEdges","sourceEdges","targetEdges");long sum=0;
            for(String k:List.of("knowledgeNodes","evidenceNodes","factNodes","hasEvidenceEdges","sourceEdges","targetEdges")){long v=integer(counts,k,0,Integer.MAX_VALUE);if(k.endsWith("Nodes"))sum+=v;}
            if(!n.get("model").isNull()||!n.get("dimensions").isNull()||sum!=total)throw invalid();
        }
        return new Payload(n);
    }
    public static Payload remove(JsonNode n){integer(n,"contractVersion",2,2);ObjectNode old=n.deepCopy();old.put("contractVersion",1);RagContracts.remove(old);return new Payload(n);}
    public static Payload removalReceipt(JsonNode n){
        fields(n,"contractVersion","jobId","attemptNo","generation","configHash","items");integer(n,"contractVersion",2,2);id(n,"jobId");integer(n,"attemptNo",1,Integer.MAX_VALUE);string(n,"generation","[A-Za-z0-9_-]{1,64}");hash(n,"configHash");
        var items=n.get("items");if(!items.isArray()||items.isEmpty()||items.size()>64)throw invalid();var ids=new HashSet<String>();
        for(var item:items){fields(item,"artifactId","status","errorCode");if(!ids.add(id(item,"artifactId")))throw invalid();String status=string(item,"status","DELETED|ABSENT|ERROR");if(status.equals("ERROR"))string(item,"errorCode","[A-Z][A-Z0-9_]{0,79}");else if(!item.get("errorCode").isNull())throw invalid();}
        return new Payload(n);
    }
    public static Payload message(JsonNode n){
        fields(n,"schemaVersion","namespace","dispatchId","dispatchVersion","jobId","jobType","generationId","targetId","targetEpoch","traceId");
        integer(n,"schemaVersion",1,1);string(n,"namespace","[A-Za-z0-9_-]{1,64}");id(n,"dispatchId");integer(n,"dispatchVersion",1,Long.MAX_VALUE);id(n,"jobId");id(n,"generationId");string(n,"jobType","VECTOR_INDEX|GRAPH_SYNC|REMOVE_INDEX");string(n,"traceId","[A-Za-z0-9_-]{1,64}");
        if(n.get("targetId").isNull()!=n.get("targetEpoch").isNull()||!n.path("jobType").asText().equals("REMOVE_INDEX")&&n.get("targetId").isNull())throw invalid();
        if(!n.get("targetId").isNull()){id(n,"targetId");integer(n,"targetEpoch",1,Long.MAX_VALUE);}
        if(IndexManifest.canonical(n).getBytes(StandardCharsets.UTF_8).length>4096)throw invalid();return new Payload(n);
    }
    public static void requireContext(JsonNode request,JsonNode authorized){
        for(String k:List.of("jobId","attemptNo","generation","artifactId","channel","configHash","contentHash","factHash","batchCount"))if(!request.has(k)||!authorized.has(k)||!IndexManifest.canonical(request.get(k)).equals(IndexManifest.canonical(authorized.get(k))))throw invalid();
    }
}
