package cn.tcm.platform.knowledge.application;

import cn.tcm.platform.content.ContentSupport;
import java.text.Normalizer;
import java.util.*;

import static cn.tcm.platform.content.ContentSupport.visible;

/** Request-local dictionary. Never cache visibility or a user's decisions between requests. */
final class HerbMatches {
    record Match(String resourceId,String revisionId,String canonicalName,String input,String matchedBy) {}
    private final ContentSupport content;
    private final Map<String,List<Match>> index=new HashMap<>();
    private boolean loaded;

    HerbMatches(ContentSupport content){this.content=content;}

    static String display(String value){
        return Normalizer.normalize(value,Normalizer.Form.NFKC).strip().replaceAll("(?U)\\s+"," ");
    }
    static String key(String value){return display(value).toLowerCase(Locale.ROOT);}

    static List<String> aliases(String name,String text){
        Map<String,String> result=new LinkedHashMap<>();
        for(String part:text.split("[,，、|;；\\r\\n]+")){
            String alias=display(part);
            if(!alias.isBlank() && !key(name).equals(key(alias)))result.putIfAbsent(key(alias),alias);
        }
        return List.copyOf(result.values());
    }

    private void load(){
        content.db.query("""
            SELECT r.id,n.revision_id,n.canonical_name,a.alias
            FROM content_resources r JOIN content_revisions v ON v.id=r.published_revision_id AND v.resource_id=r.id
            JOIN knowledge_revision_names n ON n.revision_id=v.id
            LEFT JOIN knowledge_revision_aliases a ON a.revision_id=v.id
            WHERE n.knowledge_type='HERB' AND
            """+visible("r","v")+" ORDER BY r.id,a.alias",rs->{
            String resource=rs.getString(1), revision=rs.getString(2), name=rs.getString(3), alias=rs.getString(4);
            add(new Match(resource,revision,name,name,"NAME"));
            if(alias!=null)add(new Match(resource,revision,name,alias,"ALIAS"));
        });
        loaded=true;
    }
    private void add(Match m){
        var matches=index.computeIfAbsent(key(m.input()),k->new ArrayList<>());
        if(matches.isEmpty() || !matches.get(matches.size()-1).revisionId().equals(m.revisionId()))matches.add(m);
    }
    List<Match> find(String name,List<String> aliases){
        if(!loaded)load();
        Map<String,Match> result=new LinkedHashMap<>();
        var inputs=new ArrayList<String>();
        inputs.add(name);
        inputs.addAll(aliases);
        for(String input:inputs){
            for(var option:index.getOrDefault(key(input),List.of()))result.putIfAbsent(option.revisionId(),option);
        }
        return List.copyOf(result.values());
    }
}
