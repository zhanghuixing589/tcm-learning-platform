package cn.tcm.platform.qa.domain;

import com.fasterxml.jackson.databind.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Canonical UTF-8 with code point ordering; arrays with positional meaning stay ordered. */
public final class IndexManifest {
    private static final ObjectMapper JSON=new ObjectMapper();
    public static final Comparator<String> CODE_POINTS=(a,b)->Arrays.compare(a.codePoints().toArray(),b.codePoints().toArray());
    private IndexManifest(){}
    public static String canonical(JsonNode n){var output=new StringBuilder();render(normalize(n,null),output);return output.toString();}
    private static void quote(String text,StringBuilder output){
        output.append('"');
        for(int i=0;i<text.length();i++){char c=text.charAt(i);switch(c){
            case '"'->output.append("\\\"");case '\\'->output.append("\\\\");case '\b'->output.append("\\b");case '\f'->output.append("\\f");case '\n'->output.append("\\n");case '\r'->output.append("\\r");case '\t'->output.append("\\t");
            default->{if(c<32)output.append(String.format(java.util.Locale.ROOT,"\\u%04x",(int)c));else output.append(c);}
        }}output.append('"');
    }
    private static void render(JsonNode n,StringBuilder output){
        if(n.isTextual()){quote(n.asText(),output);return;}
        if(n.isObject()){output.append('{');var fields=n.fields();boolean first=true;while(fields.hasNext()){var e=fields.next();if(!first)output.append(',');first=false;quote(e.getKey(),output);output.append(':');render(e.getValue(),output);}output.append('}');return;}
        if(n.isArray()){output.append('[');boolean first=true;for(var value:n){if(!first)output.append(',');first=false;render(value,output);}output.append(']');return;}
        output.append(n.toString());
    }
    private static JsonNode normalize(JsonNode n,String field){
        if(n==null)throw new IllegalArgumentException("Missing canonical value");
        if(n.isNull()||n.isBoolean())return n;
        if(n.isTextual()){
            String text=n.textValue();
            for(int i=0;i<text.length();i++)if(Character.isSurrogate(text.charAt(i))){if(!Character.isHighSurrogate(text.charAt(i))||i+1==text.length()||!Character.isLowSurrogate(text.charAt(++i)))throw new IllegalArgumentException("Invalid Unicode");}
            return n;
        }
        if(n.isIntegralNumber()&&n.canConvertToLong())return n;
        if(n.isObject()){
            var result=JSON.createObjectNode();var keys=new TreeSet<String>(CODE_POINTS);n.fieldNames().forEachRemaining(keys::add);
            for(String key:keys){normalize(JSON.getNodeFactory().textNode(key),null);result.set(key,normalize(n.get(key),key));}return result;
        }
        if(n.isArray()){
            var values=new ArrayList<JsonNode>();n.forEach(x->values.add(normalize(x,null)));
            if("aliases".equals(field)){
                var aliases=new TreeSet<String>(CODE_POINTS);for(var v:values){if(!v.isTextual())throw new IllegalArgumentException("Invalid aliases");aliases.add(v.asText());}
                var result=JSON.createArrayNode();aliases.forEach(result::add);return result;
            }
            String[] keys=switch(field==null?"":field){case "chunks"->new String[]{"chunkKey"};case "facts"->new String[]{"factKey"};case "nodes"->new String[]{"resourceId","revisionId"};default->null;};
            if(keys!=null){for(var value:values)for(String key:keys)if(!value.hasNonNull(key)||!value.get(key).isTextual())throw new IllegalArgumentException("Missing array key");values.sort((a,b)->{for(String key:keys){int c=CODE_POINTS.compare(a.get(key).asText(),b.get(key).asText());if(c!=0)return c;}return 0;});}
            var result=JSON.createArrayNode();values.forEach(result::add);return result;
        }
        throw new IllegalArgumentException("Canonical input forbids floats and arbitrary objects");
    }
    public static String hash(JsonNode n){return textHash(canonical(n));}
    public static String contentHash(JsonNode snapshot){return hash(snapshot);}
    public static String factHash(JsonNode snapshot){var facts=JSON.createObjectNode();facts.set("facts",snapshot.get("facts"));facts.set("nodes",snapshot.get("nodes"));return hash(facts);}
    public static String textHash(String text){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));}catch(Exception e){throw new IllegalStateException(e);}}
    public static String batchHash(JsonNode n){var value=JSON.createObjectNode();for(String k:List.of("batchNo","batchCount","channel","contentHash","chunks","facts","nodes"))value.set(k,n.get(k));return hash(value);}
}
