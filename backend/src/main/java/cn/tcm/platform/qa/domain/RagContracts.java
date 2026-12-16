package cn.tcm.platform.qa.domain;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;

/** Internal v1 types; no public or indexing route is installed by this class. */
public final class RagContracts {
    private RagContracts() {}
    public record IndexResult(int contractVersion,String artifactId,String contentHash,int actualCount,String resultDigest){}
    public record RemovalResult(int contractVersion,String generation,List<String> artifactIds,int removedCount){public RemovalResult{artifactIds=List.copyOf(artifactIds);}}
    public record RetrievalHit(String artifactId,String revisionId,String evidenceId,String segmentId,String channel,String metricName,Double rawMetric,String quoteHash,String text){}
    public record RetrievalResult(int contractVersion,String generation,String configHash,List<RetrievalHit> hits){public RetrievalResult{hits=List.copyOf(hits);}}
    public static IndexResult indexResult(JsonNode n){
        fields(n,"contractVersion","artifactId","contentHash","actualCount","resultDigest");integer(n,"contractVersion",1,1);
        return new IndexResult(1,id(n,"artifactId"),hash(n,"contentHash"),integer(n,"actualCount",0,Integer.MAX_VALUE),hash(n,"resultDigest"));
    }
    public static RemovalResult removeResult(JsonNode n){
        fields(n,"contractVersion","generation","artifactIds","removedCount");integer(n,"contractVersion",1,1);
        var ids=n.get("artifactIds");if(!ids.isArray()||ids.isEmpty()||ids.size()>64)throw invalid();var list=new ArrayList<String>();
        for(var v:ids){var holder=com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode().set("id",v);list.add(id(holder,"id"));}
        if(new HashSet<>(list).size()!=list.size())throw invalid();
        return new RemovalResult(1,string(n,"generation","[A-Za-z0-9_-]{1,64}"),list,integer(n,"removedCount",0,Integer.MAX_VALUE));
    }
    public static RetrievalResult retrieveResult(JsonNode n){
        fields(n,"contractVersion","generation","configHash","hits");integer(n,"contractVersion",1,1);
        var hits=n.get("hits");if(!hits.isArray()||hits.size()>50)throw invalid();var result=new ArrayList<RetrievalHit>();
        for(var h:hits){fields(h,"artifactId","revisionId","evidenceId","segmentId","channel","metricName","rawMetric","quoteHash","text");
            String channel=string(h,"channel","VECTOR|STRUCTURED|GRAPH"),artifact=h.get("artifactId").isNull()?null:id(h,"artifactId");
            if(artifact==null&&!channel.equals("STRUCTURED"))throw invalid();Double raw=null;var metric=h.get("rawMetric");
            if(!metric.isNull()){if(!metric.isNumber()||!Double.isFinite(metric.doubleValue()))throw invalid();raw=metric.doubleValue();}
            String text=string(h,"text",null);if(text.isBlank()||text.codePointCount(0,text.length())>8000)throw invalid();
            result.add(new RetrievalHit(artifact,id(h,"revisionId"),id(h,"evidenceId"),h.get("segmentId").isNull()?null:id(h,"segmentId"),channel,string(h,"metricName","[A-Za-z0-9_.-]{1,40}"),raw,hash(h,"quoteHash"),text));}
        return new RetrievalResult(1,string(n,"generation","[A-Za-z0-9_-]{1,64}"),hash(n,"configHash"),result);
    }
    public record Removal(int contractVersion,String jobId,int attemptNo,String generation,String configHash,List<String> artifactIds){public Removal{artifactIds=List.copyOf(artifactIds);}}
    public record Retrieval(int contractVersion,String generation,String configHash,String question,List<String> channels,int topK,String templateId,Map<String,String> parameters){public Retrieval{channels=List.copyOf(channels);parameters=Map.copyOf(parameters);}}
    public static Removal remove(JsonNode n){
        fields(n,"contractVersion","jobId","attemptNo","generation","configHash","artifactIds");integer(n,"contractVersion",1,1);
        var ids=n.get("artifactIds");if(!ids.isArray()||ids.isEmpty()||ids.size()>64)throw invalid();var values=new ArrayList<String>();
        for(var v:ids){var holder=com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode().set("id",v);values.add(id(holder,"id"));}
        if(new HashSet<>(values).size()!=values.size())throw invalid();
        return new Removal(1,id(n,"jobId"),integer(n,"attemptNo",1,Integer.MAX_VALUE),string(n,"generation","[A-Za-z0-9_-]{1,64}"),hash(n,"configHash"),values);
    }
    public static Retrieval retrieve(JsonNode n){
        fields(n,"contractVersion","generation","configHash","question","channels","topK","templateId","parameters");integer(n,"contractVersion",1,1);
        String question=string(n,"question",null);if(question.isBlank()||question.codePointCount(0,question.length())>4000)throw invalid();
        var channels=n.get("channels");if(!channels.isArray()||channels.isEmpty()||channels.size()>3)throw invalid();var list=new ArrayList<String>();
        for(var c:channels){if(!c.isTextual()||!c.asText().matches("VECTOR|STRUCTURED|GRAPH")||list.contains(c.asText()))throw invalid();list.add(c.asText());}
        var params=n.get("parameters");if(!params.isObject())throw invalid();var values=new HashMap<String,String>();String template=null;
        if(n.get("templateId").isNull()){if(!params.isEmpty()||list.contains("GRAPH"))throw invalid();}
        else {template=string(n,"templateId","NAME_LOOKUP|FORMULA_INGREDIENTS|RELATED_KNOWLEDGE");
            if(template.equals("NAME_LOOKUP")){fields(params,"canonicalName");String name=string(params,"canonicalName",null);if(name.isBlank()||name.codePointCount(0,name.length())>160)throw invalid();values.put("canonicalName",name);}
            else{fields(params,"resourceId");values.put("resourceId",id(params,"resourceId"));}}
        return new Retrieval(1,string(n,"generation","[A-Za-z0-9_-]{1,64}"),hash(n,"configHash"),question,list,integer(n,"topK",1,50),template,values);
    }
    public record Chunk(String chunkKey,String resourceId,String evidenceId,String revisionId,String documentId,String parseRunId,
                        String readingEditionId,String segmentId,String quoteHash,String text,JsonNode locator) {
        public Chunk { locator=locator.deepCopy(); }
        @Override public JsonNode locator(){return locator.deepCopy();}
    }
    public record ProjectionNode(String resourceId,String revisionId,String knowledgeType,String canonicalName,List<String> aliases){public ProjectionNode{aliases=List.copyOf(aliases);}}
    public record Upsert(int contractVersion,String jobId,int attemptNo,String generation,String artifactId,
                         String channel,String configHash,String contentHash,List<Chunk> chunks,List<JsonNode> facts,List<ProjectionNode> nodes) {
        public Upsert {chunks=List.copyOf(chunks);facts=facts.stream().map(x -> (JsonNode)x.deepCopy()).toList();nodes=List.copyOf(nodes);}
        @Override public List<JsonNode> facts(){return facts.stream().map(x -> (JsonNode)x.deepCopy()).toList();}
    }
    public static Upsert upsert(JsonNode n) {
        fields(n,"contractVersion","jobId","attemptNo","generation","artifactId","channel","configHash","contentHash","chunks","facts","nodes");
        integer(n,"contractVersion",1,1);int attempt=integer(n,"attemptNo",1,Integer.MAX_VALUE);
        String generation=string(n,"generation","[A-Za-z0-9_-]{1,64}");
        String channel=string(n,"channel","VECTOR|GRAPH");
        var chunks=n.get("chunks");if(!chunks.isArray()||chunks.isEmpty()||chunks.size()>64)throw invalid();
        var result=new ArrayList<Chunk>();var keys=new HashSet<String>();
        for(var c:chunks) {
            fields(c,"chunkKey","resourceId","evidenceId","revisionId","documentId","parseRunId","readingEditionId","segmentId","quoteHash","text","locator");
            String key=string(c,"chunkKey","[A-Za-z0-9_-]{1,80}");if(!keys.add(key))throw invalid();
            String text=string(c,"text",null);if(text.isBlank()||text.codePointCount(0,text.length())>8000)throw invalid();
            String edition=id(c,"readingEditionId");var locator=c.get("locator");fields(locator,"schemaVersion","editionId","ranges");
            integer(locator,"schemaVersion",2,2);if(!edition.equals(id(locator,"editionId")))throw invalid();
            var ranges=locator.get("ranges");if(!ranges.isArray()||ranges.isEmpty()||ranges.size()>100)throw invalid();
            for(var range:ranges){fields(range,"blockId","unitId","localId","start","end");id(range,"blockId");id(range,"unitId");String local=string(range,"localId",null);if(local.isEmpty()||local.codePointCount(0,local.length())>80)throw invalid();int start=integer(range,"start",0,Integer.MAX_VALUE);int end=integer(range,"end",1,Integer.MAX_VALUE);if(end<=start)throw invalid();}
            result.add(new Chunk(key,id(c,"resourceId"),id(c,"evidenceId"),id(c,"revisionId"),id(c,"documentId"),id(c,"parseRunId"),edition,c.get("segmentId").isNull()?null:id(c,"segmentId"),hash(c,"quoteHash"),text,locator));
        }
        var nodes=n.get("nodes");if(!nodes.isArray()||nodes.size()>128)throw invalid();var identities=new HashSet<String>();var projections=new ArrayList<ProjectionNode>();
        for(var node:nodes){fields(node,"resourceId","revisionId","knowledgeType","canonicalName","aliases");String resource=id(node,"resourceId"),revision=id(node,"revisionId");
            if(!identities.add(resource+":"+revision))throw invalid();String type=string(node,"knowledgeType","CONCEPT|HERB|FORMULA|EFFECT|SYMPTOM|MERIDIAN");String name=string(node,"canonicalName",null);if(name.isBlank()||name.codePointCount(0,name.length())>160)throw invalid();
            var aliases=node.get("aliases");if(!aliases.isArray()||aliases.size()>200)throw invalid();var labels=new ArrayList<String>();for(var alias:aliases){if(!alias.isTextual()||alias.asText().isBlank()||alias.asText().codePointCount(0,alias.asText().length())>160||labels.contains(alias.asText()))throw invalid();labels.add(alias.asText());}
            projections.add(new ProjectionNode(resource,revision,type,name,labels));}
        if(channel.equals("GRAPH")&&(projections.isEmpty()||result.stream().anyMatch(c->!identities.contains(c.resourceId()+":"+c.revisionId()))))throw invalid();
        var facts=n.get("facts");if(!facts.isArray()||facts.size()>64)throw invalid();var edges=new ArrayList<JsonNode>();
        for(var f:facts){fields(f,"sourceResourceId","sourceRevisionId","targetResourceId","targetRevisionId","relationType","evidenceId","role","doseText");
            String source=id(f,"sourceResourceId"),revision=id(f,"sourceRevisionId"),evidence=id(f,"evidenceId");
            String target=id(f,"targetResourceId"),targetRevision=id(f,"targetRevisionId");if(source.equals(target)||!identities.contains(source+":"+revision)||!identities.contains(target+":"+targetRevision))throw invalid();
            string(f,"relationType","CONTAINS|HAS_EFFECT|INDICATED_FOR|ENTERS_MERIDIAN|COMPATIBLE_WITH|RELATED_TO");
            for(var key:List.of("role","doseText"))if(!f.get(key).isNull()){String value=string(f,key,null);if(value.codePointCount(0,value.length())>(key.equals("role")?40:160))throw invalid();}
            if(result.stream().noneMatch(c->c.resourceId().equals(source)&&c.revisionId().equals(revision)&&c.evidenceId().equals(evidence)))throw invalid();edges.add(f.deepCopy());}
        return new Upsert(1,id(n,"jobId"),attempt,generation,id(n,"artifactId"),channel,hash(n,"configHash"),hash(n,"contentHash"),result,edges,projections);
    }
    private static String id(JsonNode n,String key){String value=string(n,key,"[1-9][0-9]{0,18}");try{Long.parseLong(value);}catch(NumberFormatException e){throw invalid();}return value;}
    private static String hash(JsonNode n,String key){return string(n,key,"[a-f0-9]{64}");}
    private static String string(JsonNode n,String key,String pattern){var v=n.get(key);if(v==null||!v.isTextual()||pattern!=null&&!v.asText().matches(pattern))throw invalid();return v.asText();}
    private static int integer(JsonNode n,String key,int min,int max){var v=n.get(key);if(v==null||!v.isIntegralNumber()||!v.canConvertToInt()||v.intValue()<min||v.intValue()>max)throw invalid();return v.intValue();}
    private static void fields(JsonNode n,String... names){if(n==null||!n.isObject()||n.size()!=names.length)throw invalid();for(var key:names)if(!n.has(key))throw invalid();}
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("Invalid internal QA v1 payload");}
}
