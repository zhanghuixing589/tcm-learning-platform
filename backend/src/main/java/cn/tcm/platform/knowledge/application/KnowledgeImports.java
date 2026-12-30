package cn.tcm.platform.knowledge.application;

import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.knowledge.api.KnowledgeDtos.KnowledgeInput;
import cn.tcm.platform.knowledge.api.KnowledgeImportController.Decision;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;
import static cn.tcm.platform.common.ApiException.*;

@Service
public class KnowledgeImports {
    private final ContentSupport c;
    private final KnowledgeService knowledge;
    private final ObjectMapper json;
    public KnowledgeImports(ContentSupport c, KnowledgeService knowledge, ObjectMapper json) {
        this.c=c;
        this.knowledge=knowledge;
        this.json=json;
    }
    private String encode(Object value){
        try {return json.writeValueAsString(value);}
        catch(JsonProcessingException e){throw new IllegalStateException(e);}
    }
    private List<String> cells(Object value){
        try {return Arrays.asList(json.readValue(value.toString(),String[].class));}
        catch(JsonProcessingException e){throw new IllegalStateException(e);}
    }
    private void require(long actor){c.require(actor,"knowledge:submit");}

    @Transactional(readOnly=true)
    public Object formulaInput(long actor,long resource){
        require(actor);
        var records=c.db.queryForList("""
            SELECT s.batch_id,s.row_no,s.raw_cells,b.field_mapping
            FROM knowledge_import_rows s JOIN knowledge_import_batches b ON b.id=s.batch_id
            JOIN content_resources r ON r.id=s.draft_id
            JOIN content_revisions v ON v.resource_id=r.id
            WHERE s.kind='FORMULA' AND s.draft_id=? AND b.owner_id=? AND r.owner_id=?
            AND v.revision_state='DRAFT' AND v.version_no=(SELECT MAX(version_no) FROM content_revisions WHERE resource_id=r.id)
            """,resource,actor,actor);
        if(records.isEmpty())return Map.of();
        var row=records.get(0);
        var fields=mapping(row);
        var raw=cells(row.get("raw_cells"));
        return map("batchId",sid(row.get("batch_id")),"rowNo",row.get("row_no"),
            "composition",fields.get(raw,"composition",""),"reference",fields.get(raw,"reference",""));
    }

    @Transactional(readOnly=true)
    public Object composition(long actor,String input,boolean exact){
        require(actor);
        var herbs=new HerbMatches(c);
        String value=text(input,exact?160:16384,true);
        if(exact)return map("matches",herbs.find(value,List.of()));
        return map("items",FormulaComposition.parse(value,herbs));
    }
    public Object preview(long actor, MultipartFile file){
        require(actor);
        var f=ImportFile.read(file);
        return map("headers",f.headers(),"total",f.rows().size(),"sample",f.rows().stream().limit(5).toList());
    }

    private record Mapping(String type,List<String> fields) {
        private static final Set<String> TYPES=Set.of("HERB","CONCEPT","FORMULA","MERIDIAN","EFFECT","SYMPTOM");
        void check(int size){
            if(!TYPES.contains(type) || fields.size()!=size ||
               !Set.of("name","title","type","body","composition","reference","aliases","extra","skip").containsAll(fields))
                throw invalid("请为每列选择有效字段");
            for(String key:List.of("name","title","type","body","composition","reference","aliases")){
                if(Collections.frequency(fields,key)>1) throw invalid("目标字段不能重复");
            }
            if(!fields.contains("name") || !(fields.contains("body") || fields.contains("composition")))
                throw invalid("需要映射名称及正文或组成");
        }
        String get(List<String> row,String key,String fallback){
            int index=fields.indexOf(key);
            return index<0 || index>=row.size()?fallback:row.get(index).strip();
        }
        List<String> aliases(String name,List<String> row){
            return HerbMatches.aliases(name,get(row,"aliases",""));
        }
        String problem(List<String> row,String kind,String name){
            if(row.size()!=fields.size())return "WIDTH";
            if(!TYPES.contains(kind))return "TYPE";
            if(name.isEmpty() || name.length()>160 || get(row,"title",name).length()>255)return "NAME";
            if(get(row,"body","").isEmpty() && get(row,"composition","").isEmpty())return "EMPTY";
            var aliases=aliases(name,row);
            if(aliases.size()>50 || aliases.stream().anyMatch(a->a.length()>160))return "ALIASES";
            return "READY";
        }
        String body(List<String> headers,List<String> row){
            var lines=new StringJoiner("\n");
            for(int i=0;i<fields.size();i++){
                String value=row.get(i).strip();
                if(value.isEmpty())continue;
                switch(fields.get(i)){
                    case "body" -> lines.add(value);
                    case "composition" -> lines.add("组成："+value);
                    case "reference" -> lines.add("原始出处（待核对）："+value);
                    case "extra" -> lines.add(headers.get(i)+"："+value);
                }
            }
            return lines.toString();
        }
    }
    private static MessageDigest digest(){
        try{return MessageDigest.getInstance("SHA-256");}
        catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    private record Candidate(int number,String kind,String name,String problem){}
    private static String key(String kind,String name){return kind+":"+name.toLowerCase(Locale.ROOT);}

    @Transactional
    public Object stage(long actor,MultipartFile file,String type,List<String> fields){
        require(actor);
        var f=ImportFile.read(file);
        var mapping=new Mapping(type,fields);
        mapping.check(f.headers().size());
        var hash=digest();
        hash.update(jsonBytes(mapping));
        hash.update(jsonBytes(f.headers()));
        var seen=new HashSet<List<String>>();
        var names=new HashMap<String,Integer>();
        var candidates=new ArrayList<Candidate>();
        var herbs=new HerbMatches(c);
        for(var row:f.rows()){
            hash.update(jsonBytes(row));
            String kind=mapping.get(row,"type",type).toUpperCase(Locale.ROOT);
            String name=mapping.get(row,"name","");
            if("HERB".equals(kind))name=HerbMatches.display(name);
            String issue=mapping.problem(row,kind,name);
            if(!seen.add(row.stream().map(String::strip).toList()))issue="DUPLICATE";
            else if(issue.equals("READY"))names.merge(key(kind,name),1,Integer::sum);
            candidates.add(new Candidate(candidates.size()+1,kind,name,issue));
        }
        String fingerprint=HexFormat.of().formatHex(hash.digest());
        long id;
        try{
            id=c.insert("INSERT INTO knowledge_import_batches(owner_id,fingerprint,filename,headers,field_mapping,row_count) VALUES(?,?,?,?,?,?)",
                actor,fingerprint,f.filename(),encode(f.headers()),encode(mapping),candidates.size());
        }catch(DuplicateKeyException e){
            return map("id",sid(c.row("SELECT id FROM knowledge_import_batches WHERE owner_id=? AND fingerprint=? FOR UPDATE",actor,fingerprint).get("id")),"reused",true);
        }
        // Bound the size of each INSERT independently of JDBC rewrite settings.
        var values=new ArrayList<Object>();
        for(var item:candidates){
            String issue=item.problem;
            if(issue.equals("READY") && names.get(key(item.kind,item.name))>1)issue="CONFLICT";
            if(issue.equals("READY") && item.kind.equals("HERB")){
                var aliases=mapping.aliases(item.name,f.rows().get(item.number-1));
                int count=herbs.find(item.name,aliases).size();
                if(count>0)issue=count==1?"MATCH":"AMBIGUOUS";
            }
            Collections.addAll(values,id,item.number,encode(f.rows().get(item.number-1)),
                item.kind.length()>24?"":item.kind,item.name.length()>160?"":item.name,issue);
            if(values.size()>=600 || item.number==candidates.size()){
                c.db.update("INSERT INTO knowledge_import_rows(batch_id,row_no,raw_cells,kind,entry_name,issue) VALUES "+
                    String.join(",",Collections.nCopies(values.size()/6,"(?,?,?,?,?,?)")),values.toArray());
                values.clear();
            }
        }
        c.db.update("""
            UPDATE knowledge_import_rows s JOIN knowledge_entries k ON k.knowledge_type=s.kind AND k.canonical_name=s.entry_name
            JOIN content_resources r ON r.id=k.resource_id JOIN content_revisions v ON v.id=r.published_revision_id
            SET s.issue='EXISTING' WHERE s.batch_id=? AND s.issue='READY' AND
            """+visible("r","v"),id);
        c.db.update("""
            UPDATE knowledge_import_rows s JOIN knowledge_revision_names n
              ON n.knowledge_type=s.kind AND n.canonical_name=s.entry_name
            JOIN content_revisions v ON n.revision_id=v.id JOIN content_resources r ON r.id=v.resource_id
            SET s.issue='OWN' WHERE s.batch_id=? AND s.issue='READY' AND r.owner_id=?
              AND v.version_no=(SELECT MAX(version_no) FROM content_revisions WHERE resource_id=r.id)
            """,id,actor);
        c.audit(actor,"IMPORT_STAGE","KNOWLEDGE_BATCH",id);
        return map("id",""+id,"reused",false);
    }
    private byte[] jsonBytes(Object value){return encode(value).getBytes(java.nio.charset.StandardCharsets.UTF_8);}

    private int offset(int page){
        if(page<1 || page>1000000)throw invalid("页码无效");
        return (page-1)*20;
    }
    public Object batches(long actor,int page){
        require(actor);
        var list=c.db.queryForList("""
            SELECT CAST(id AS CHAR) AS id, filename, row_count AS total, created_at AS createdAt
            FROM knowledge_import_batches WHERE owner_id=? ORDER BY id DESC LIMIT 20 OFFSET ?
            """,actor,offset(page));
        list.forEach(row->row.put("createdAt",utc(row.get("createdAt"))));
        return map("items",list,"total",c.count("SELECT COUNT(*) FROM knowledge_import_batches WHERE owner_id=?",actor));
    }
    private Map<String,Object> batch(long actor,long id,boolean lock){
        require(actor);
        return c.row("SELECT * FROM knowledge_import_batches WHERE id=? AND owner_id=?"+(lock?" FOR UPDATE":""),id,actor);
    }
    private Mapping mapping(Map<String,Object> batch){
        try{return json.readValue(sid(batch.get("field_mapping")),Mapping.class);}
        catch(JsonProcessingException e){throw new IllegalStateException(e);}
    }
    private static final String STATUS="CASE WHEN skipped THEN 'SKIPPED' WHEN herb_revision_id IS NOT NULL THEN 'LINKED' ELSE issue END";
    private static final Set<String> UNRESOLVED=Set.of("READY","MATCH","AMBIGUOUS","CONFLICT","EXISTING","OWN");
    private static final Set<String> NEW_DRAFT=Set.of("READY","MATCH","AMBIGUOUS");

    @Transactional(readOnly=true)
    public Object rows(long actor,long id,String issue,String q,int page){
        var batch=batch(actor,id,false);
        var stats=new LinkedHashMap<String,Long>();
        for(var s:c.db.queryForList("SELECT "+STATUS+" AS state,COUNT(*) AS n FROM knowledge_import_rows WHERE batch_id=? GROUP BY state",id))
            stats.put(sid(s.get("state")),number(s.get("n")));
        var args=new ArrayList<Object>();
        args.add(id);
        String where=" FROM knowledge_import_rows WHERE batch_id=?";
        if(!issue.isBlank()){where+=" AND "+STATUS+"=?";args.add(issue);}
        if(!q.isBlank()){
            where+=" AND (LOCATE(?,entry_name)>0 OR LOCATE(?,draft_name)>0)";
            args.add(text(q,160,true));
            args.add(q.trim());
        }
        long total=c.count("SELECT COUNT(*)"+where,args.toArray());
        args.add(offset(page));
        var headers=cells(batch.get("headers"));
        var mapping=mapping(batch);
        var items=c.db.queryForList("""
            SELECT row_no AS rowNo, kind, entry_name AS name, draft_name AS draftName, lock_version AS version,
                raw_cells AS cells, CAST(draft_id AS CHAR) AS draftId, herb_revision_id, issue AS originalIssue,
            """+STATUS+" AS issue"+where+" ORDER BY row_no LIMIT 20 OFFSET ?",args.toArray());
        var herbs=new HerbMatches(c);
        for(var item:items){
            var raw=cells(item.get("cells"));
            item.put("cells",raw);
            String name=sid(item.get("name")), state=sid(item.get("issue"));
            String revision=sid(item.remove("herb_revision_id"));
            boolean ready=NEW_DRAFT.contains(state);
            if("HERB".equals(item.get("kind")) && (UNRESOLVED.contains(state)||revision!=null)){
                name=HerbMatches.display(name);
                var aliases=mapping.aliases(name,raw);
                var matches=herbs.find(name,aliases);
                item.put("name",name);
                item.put("aliases",aliases);
                item.put("matches",matches);
                if(revision!=null){
                    item.put("linked",matches.stream().filter(m->m.revisionId().equals(revision)).findFirst().orElse(null));
                }
                ready=ready && matches.isEmpty();
            }
            item.put("canDraft",ready);
            if(ready)item.put("body",mapping.body(headers,raw));
        }
        return map("filename",batch.get("filename"),"headers",headers,"mapping",mapping,"stats",stats,"items",items,"total",total);
    }

    @Transactional(readOnly=true)
    public Object formulas(long actor,long id,int no,int page){
        var batch=batch(actor,id,false);
        var row=c.row("SELECT entry_name FROM knowledge_import_rows WHERE batch_id=? AND row_no=? AND kind='FORMULA'",id,no);
        String name=sid(row.get("entry_name"));
        if(name.isBlank())throw invalid("缺少方名");
        var mapping=mapping(batch);
        String where=" FROM knowledge_import_rows WHERE batch_id=? AND kind='FORMULA' AND entry_name=?";
        var items=c.db.queryForList("SELECT row_no AS rowNo,raw_cells, draft_name AS draftName,"+STATUS+
            " AS issue"+where+" ORDER BY row_no LIMIT 20 OFFSET ?",id,name,offset(page));
        for(var item:items){
            var raw=cells(item.remove("raw_cells"));
            item.put("composition",mapping.get(raw,"composition",""));
            item.put("body",mapping.get(raw,"body",""));
            item.put("reference",mapping.get(raw,"reference",""));
        }
        var published=c.db.queryForList("""
            SELECT CAST(r.id AS CHAR) AS id, v.title FROM knowledge_entries k
            JOIN content_resources r ON r.id=k.resource_id JOIN content_revisions v ON v.id=r.published_revision_id
            WHERE k.knowledge_type='FORMULA' AND k.canonical_name=? AND
            """+visible("r","v"),name);
        return map("items",items,"total",c.count("SELECT COUNT(*)"+where,id,name),"published",published);
    }

    private Map<String,Object> lockRow(long id,int no){
        return c.row("SELECT *,skipped+0 AS skipFlag FROM knowledge_import_rows WHERE batch_id=? AND row_no=? FOR UPDATE",id,no);
    }

    @Transactional
    public Object decide(long actor,long id,int no,Decision input){
        c.row("SELECT id FROM sys_users WHERE id=? FOR UPDATE",actor);
        var batch=batch(actor,id,true);
        var row=lockRow(id,no);
        if(number(row.get("lock_version"))!=input.expectedVersion() || row.get("draft_id")!=null)
            throw conflict("记录已变化，请刷新批次");
        String kind=sid(row.get("kind")), issue=sid(row.get("issue")), name=sid(row.get("entry_name"));
        boolean skipped=number(row.get("skipFlag"))!=0, linked=row.get("herb_revision_id")!=null;
        if((skipped||linked) && !"RESTORE".equals(input.action()))throw conflict("请先恢复待整理状态");
        String draft=null;
        switch(input.action()){
            case "LINK" -> {
                if(!"HERB".equals(kind)||!UNRESOLVED.contains(issue))throw conflict("该行不能关联药材");
                long revision=ContentSupport.id(input.revisionId());
                var aliases=mapping(batch).aliases(name,cells(row.get("raw_cells")));
                var options=new HerbMatches(c).find(name,aliases);
                if(options.stream().noneMatch(m->m.revisionId().equals(""+revision)))
                    throw conflict("候选不匹配或公开版本已失效，请刷新后重新选择");
                c.db.update("UPDATE knowledge_import_rows SET herb_revision_id=?,lock_version=lock_version+1 WHERE batch_id=? AND row_no=?",revision,id,no);
            }
            case "SKIP" -> c.db.update("UPDATE knowledge_import_rows SET skipped=1,lock_version=lock_version+1 WHERE batch_id=? AND row_no=?",id,no);
            case "RESTORE" -> {
                if(!skipped && !linked)throw conflict("该行没有可撤销的整理操作");
                c.db.update("UPDATE knowledge_import_rows SET skipped=0,herb_revision_id=NULL,lock_version=lock_version+1 WHERE batch_id=? AND row_no=?",id,no);
            }
            case "VARIANT" -> {
                if(!"FORMULA".equals(kind)||!UNRESOLVED.contains(issue))throw conflict("该行不能另名生成方剂草稿");
                String variant=text(HerbMatches.display(text(input.name(),160,true)),160,true);
                if(HerbMatches.key(name).equals(HerbMatches.key(variant)) ||
                    c.count("SELECT COUNT(*) FROM knowledge_import_rows WHERE batch_id=? AND kind='FORMULA' AND (entry_name=? OR draft_name=?)",id,variant,variant)>0)
                    throw conflict("请填写与原名和批内其他方剂不同的规范名");
                draft=createDraft(actor,id,no,batch,row,variant,new HerbMatches(c));
            }
            default -> throw invalid("未知的整理操作");
        }
        c.audit(actor,"IMPORT_"+input.action(),"KNOWLEDGE_BATCH",id);
        return map("rowNo",no,"version",input.expectedVersion()+1,"draftId",draft);
    }

    @Transactional
    public Object drafts(long actor,long id,List<Integer> numbers){
        c.row("SELECT id FROM sys_users WHERE id=? FOR UPDATE",actor);
        var batch=batch(actor,id,true);
        var ids=new ArrayList<String>();
        var herbs=new HerbMatches(c);
        for(int no:new TreeSet<>(numbers)){
            var row=lockRow(id,no);
            if(row.get("draft_id")!=null){ids.add(sid(row.get("draft_id")));continue;}
            if(number(row.get("skipFlag"))!=0 || row.get("herb_revision_id")!=null || !NEW_DRAFT.contains(row.get("issue")))
                throw conflict("请先处理重复、冲突或异常记录");
            ids.add(createDraft(actor,id,no,batch,row,sid(row.get("entry_name")),herbs));
        }
        return map("ids",ids);
    }

    private String createDraft(long actor,long id,int no,Map<String,Object> batch,Map<String,Object> row,
                               String name,HerbMatches herbs){
        String kind=sid(row.get("kind"));
        var raw=cells(row.get("raw_cells"));
        var mapping=mapping(batch);
        if("HERB".equals(kind))name=HerbMatches.display(name);
        var aliases=mapping.aliases(name,raw);
        if("HERB".equals(kind) && !herbs.find(name,aliases).isEmpty())
            throw conflict("第 "+no+" 条命中公开药材，请确认关联");
        if(c.count("""
            SELECT COUNT(*) FROM knowledge_revision_names n JOIN content_revisions v ON n.revision_id=v.id
            JOIN content_resources r ON v.resource_id=r.id WHERE n.knowledge_type=? AND n.canonical_name=? AND
            ((r.owner_id=? AND v.version_no=(SELECT MAX(version_no) FROM content_revisions WHERE resource_id=r.id))
            OR (v.id=r.published_revision_id AND
            """+visible("r","v")+"))",kind,name,actor)>0)throw conflict("第 "+no+" 条已有同名稿件或公开知识，请核对");
        String original=mapping.get(raw,"name","");
        String title=mapping.get(raw,"title",name);
        if(title.isBlank()||title.equals(original))title=name;
        String note="结构化导入批次 "+id+" 第 "+no+" 条";
        if(!original.equals(name))note+="，原名："+original;
        var input=new KnowledgeInput(kind,name,title,mapping.body(cells(batch.get("headers")),raw),null,
            note,aliases,null,null,List.of(),List.of(),List.of(),List.of());
        String resource=sid(knowledge.create(actor,input).get("id"));
        c.db.update("UPDATE knowledge_import_rows SET draft_id=?,draft_name=?,issue='DRAFT',lock_version=lock_version+1 WHERE batch_id=? AND row_no=?",resource,name,id,no);
        return resource;
    }
}
