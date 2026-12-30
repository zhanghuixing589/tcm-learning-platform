package cn.tcm.platform.science.application;

import cn.tcm.platform.science.infrastructure.ScienceRepository;
import cn.tcm.platform.science.infrastructure.ScienceVisibility;
import cn.tcm.platform.source.infrastructure.ReadingProductAccess;
import cn.tcm.platform.source.infrastructure.SourceReadingData;

import cn.tcm.platform.common.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;

@Service
public class ScienceService {
    private final ScienceRepository repo;private final SourceReadingData data;private final ReadingProductAccess products;
    public ScienceService(ScienceRepository repo,SourceReadingData data,ReadingProductAccess products){this.repo=repo;this.data=data;this.products=products;}
    public record Rights(String licenseType,String copyrightSource,String authorizationScope,boolean publicReadingAllowed,boolean publicDownloadAllowed){}
    public record Input(String fileId,String title,Rights rights,String expectedRevisionId,com.fasterxml.jackson.databind.JsonNode metadata){}
    private long validate(long actor,Input input){
        if(input==null)throw ApiException.invalid("请填写科普资源");text(input.title(),240,true);long file=id(input.fileId());
        if(repo.support().count("SELECT COUNT(*) FROM file_objects f WHERE f.id=? AND (f.uploaded_by=? OR EXISTS(SELECT 1 FROM file_upload_grants g WHERE g.file_id=f.id AND g.user_id=?))",file,actor,actor)!=1)throw ApiException.missing();
        var r=input.rights();if(r==null||r.licenseType()==null||!Set.of("UNKNOWN","OWNED","AUTHORIZED","PUBLIC_DOMAIN","OPEN_LICENSE").contains(r.licenseType()))throw ApiException.invalid("请选择版权用途");
        text(r.copyrightSource(),4000,false);text(r.authorizationScope(),4000,false);
        if((r.publicReadingAllowed()||r.publicDownloadAllowed())&&(r.licenseType().equals("UNKNOWN")||text(r.copyrightSource(),4000,true)==null||text(r.authorizationScope(),4000,true)==null))throw ApiException.invalid("公开用途需要完整版权声明");validateMetadata(input.metadata());return file;
    }
    private long append(long actor,long resource,int version,long file,Input input){
        long revision=repo.support().insert("INSERT INTO science_revisions(resource_id,version_no,file_id,title,rights,submitted_by,metadata) VALUES(?,?,?,?,?,?,?)",resource,version,file,text(input.title(),240,true),data.encoded(input.rights()),actor,input.metadata()==null?null:data.encoded(input.metadata()));
        repo.support().db.update("UPDATE science_resources SET current_revision_id=?,lock_version=lock_version+1 WHERE id=?",revision,resource);return revision;
    }
    public record SourceBook(String requestKey,Integer expectedVersion,Input draft) {}

    @Transactional
    public Map<String,Object> fromSource(long actor,long sourceId,SourceBook request) {
        repo.requireSubmit(actor);
        if(request==null || request.expectedVersion()==null || request.requestKey()==null ||
                !request.requestKey().matches("[a-fA-F0-9]{8}(-[a-fA-F0-9]{4}){3}-[a-fA-F0-9]{12}"))
            throw ApiException.invalid("缺少来源版本或建稿请求编号");
        var c=repo.support();
        var source=c.row("""
            SELECT file_id,source_type,review_state,availability,lock_version FROM source_documents
            WHERE id=? AND submitted_by=? FOR UPDATE
            """,sourceId,actor);
        if(!"BOOK".equals(source.get("source_type")) || source.get("file_id")==null ||
                !"APPROVED".equals(source.get("review_state")) || !"ACTIVE".equals(source.get("availability")) ||
                number(source.get("lock_version"))!=request.expectedVersion())
            throw ApiException.conflict("请刷新后选择本人已审核、有效且有原件的书籍来源");
        var draft=request.draft();
        long file=validate(actor,draft);
        if(file!=number(source.get("file_id"))) throw ApiException.invalid("科普书稿必须使用该来源的原件");
        text(draft.rights().copyrightSource(),4000,true);
        text(draft.rights().authorizationScope(),4000,true);
        // requireSubmit locks this user's row, serializing retries even across different source IDs.
        if(c.count("SELECT COUNT(*) FROM science_resources WHERE submitted_by=? AND origin_request_key=?",actor,request.requestKey())>0)
            throw ApiException.conflict("本次建稿已完成，请在我的科普投稿中查看");
        long resource=c.insert("""
            INSERT INTO science_resources(submitted_by,catalog_kind,origin_source_id,origin_request_key)
            VALUES(?,'BOOK',?,?)
            """,actor,sourceId,request.requestKey());
        append(actor,resource,1,file,draft);
        c.audit(actor,"SCIENCE_BOOK_FROM_SOURCE","SCIENCE",resource);
        return repo.view(actor,resource);
    }
    @Transactional public Map<String,Object> create(long actor,Input input){repo.requireSubmit(actor);long file=validate(actor,input);long resource=repo.support().insert("INSERT INTO science_resources(submitted_by) VALUES(?)",actor);append(actor,resource,1,file,input);repo.support().audit(actor,"SCIENCE_CREATE","SCIENCE",resource);return repo.view(actor,resource);}
    @Transactional public Map<String,Object> revise(long actor,long resource,Input input){
        repo.requireSubmit(actor);var r=repo.owned(actor,resource,true);long file=validate(actor,input);
        if(input.expectedRevisionId()==null||id(input.expectedRevisionId())!=number(r.get("current_revision_id")))throw ApiException.conflict("当前修订已变化，请刷新");
        var v=repo.revision(actor,resource,null);if("IN_REVIEW".equals(v.get("review_state")))throw ApiException.conflict("当前修订已冻结");
        append(actor,resource,((Number)v.get("version_no")).intValue()+1,file,input);repo.support().audit(actor,"SCIENCE_REVISE","SCIENCE",resource);return repo.view(actor,resource);
    }
    @Transactional public Map<String,Object> process(long actor,long resource){repo.requireSubmit(actor);repo.owned(actor,resource,true);var v=repo.revision(actor,resource,null);if(!"DRAFT".equals(v.get("review_state")))throw ApiException.conflict("当前修订已冻结");return products.start(number(v.get("id")),number(v.get("file_id")));}
    public Map<String,Object> detail(long actor,long resource){return repo.view(actor,resource);}
    public PageResult<Map<String,Object>> mine(long actor,int page,int size){int offset=PageResult.offset(page,size);return new PageResult<>(page,size,repo.support().count("SELECT COUNT(*) FROM science_resources WHERE submitted_by=?",actor),repo.support().db.queryForList("SELECT id FROM science_resources WHERE submitted_by=? ORDER BY id DESC LIMIT ? OFFSET ?",Long.class,actor,size,offset).stream().map(id->repo.view(actor,id)).toList());}
    private void validateMetadata(com.fasterxml.jackson.databind.JsonNode value){
        if(value==null||value.isNull())return;
        var allowed=Set.of("summary","author","publisher","publicationYear","sourceUrl","authorizationEvidence","medicalStatements","citations","medicalTags","coverUrl","transcript","subtitles","proposedDomainIds");
        if(!value.isObject()||data.encoded(value).length()>40000)throw ApiException.invalid("Science metadata must be an object within 40000 characters");value.fieldNames().forEachRemaining(k->{if(!allowed.contains(k))throw ApiException.invalid("Unsupported science content field: "+k);});
        if(value.hasNonNull("publicationYear")&&(value.path("publicationYear").asInt()<1||value.path("publicationYear").asInt()>9999))throw ApiException.invalid("Invalid publication year");
        for(String k:List.of("sourceUrl","coverUrl"))if(value.hasNonNull(k)){String url=value.path(k).asText();if(url.length()>1500||!url.isEmpty()&&!url.startsWith("https://")&&!url.startsWith("http://")&&!url.startsWith("/images/"))throw ApiException.invalid("Invalid science URL");}
        if(value.hasNonNull("proposedDomainIds")){var ids=value.path("proposedDomainIds");if(!ids.isArray()||ids.size()>50)throw ApiException.invalid("请选择50个以内专业领域");for(var domain:ids)if(repo.support().count("SELECT COUNT(*) FROM professional_domains WHERE id=? AND active=1",id(domain.asText()))!=1)throw ApiException.invalid("专业领域不存在或已停用");}
    }
    public Map<String,Object> detail(long actor,long resource,Long revision){return revision==null?repo.view(actor,resource):repo.viewRevision(actor,resource,revision);}
    public PageResult<Map<String,Object>> catalog(long actor,int page,int size,String q,String kind){
        int offset=PageResult.offset(page,size);if(q!=null&&q.length()>100)throw ApiException.invalid("Search text exceeds 100 characters");if(kind!=null&&!kind.isBlank()&&!Set.of("BOOK","DOCUMENT").contains(kind))throw ApiException.invalid("Invalid science catalog kind");
        var args=new ArrayList<Object>();String where=" WHERE "+ScienceVisibility.publicSql("r","v");if(q!=null&&!q.isBlank()){where+=" AND LOCATE(?,v.title)>0";args.add(q.strip());}if(kind!=null&&!kind.isBlank()){where+=" AND r.catalog_kind=?";args.add(kind);}
        String from=" FROM science_resources r JOIN science_revisions v ON v.id=r.published_revision_id";long total=repo.support().count("SELECT COUNT(*)"+from+where,args.toArray());args.add(size);args.add(offset);
        return new PageResult<>(page,size,total,repo.support().db.queryForList("SELECT r.id,v.id AS revision_id"+from+where+" ORDER BY r.featured DESC,r.sort_order DESC,r.id DESC LIMIT ? OFFSET ?",args.toArray()).stream().map(r->repo.viewRevision(actor,number(r.get("id")),number(r.get("revision_id")))).toList());
    }
    public PageResult<Map<String,Object>> operations(long actor,int page,int size){repo.require(actor,"science:review");int offset=PageResult.offset(page,size);String where=" WHERE r.submitted_by<>? AND EXISTS(SELECT 1 FROM review_tasks t WHERE t.science_revision_id=r.current_revision_id OR t.science_revision_id=r.published_revision_id)";long total=repo.support().count("SELECT COUNT(*) FROM science_resources r"+where,actor);return new PageResult<>(page,size,total,repo.support().db.queryForList("SELECT r.id FROM science_resources r"+where+" ORDER BY r.id DESC LIMIT ? OFFSET ?",Long.class,actor,size,offset).stream().map(id->repo.view(actor,id)).toList());}
    public record CatalogInput(int lockVersion,String catalogKind,int sortOrder,boolean featured,List<String> nonMedicalTags,String decorativeCoverUrl,String basis,boolean decorativeCoverConfirmedNonMedical){}
    @Transactional public Map<String,Object> configure(long actor,long resource,CatalogInput input){
        repo.require(actor,"science:catalog:manage");var r=repo.support().row("SELECT * FROM science_resources WHERE id=? FOR UPDATE",resource);if(number(r.get("lock_version"))!=input.lockVersion())throw ApiException.conflict("Catalog version changed");if(!Set.of("BOOK","DOCUMENT").contains(Objects.toString(input.catalogKind(),"")))throw ApiException.invalid("Invalid catalog kind");text(input.basis(),4000,true);
        var tags=input.nonMedicalTags()==null?List.<String>of():input.nonMedicalTags();if(tags.size()>10)throw ApiException.invalid("Too many display tags");for(String tag:tags){text(tag,80,true);if(ScienceRiskPolicy.medicalText(tag))throw ApiException.conflict("Medical display changes require a new reviewed content revision");}
        String cover=input.decorativeCoverUrl();if(cover!=null&&!cover.isBlank()&&!input.decorativeCoverConfirmedNonMedical())throw ApiException.conflict("Decorative cover requires explicit non-medical confirmation; medical changes require a content revision");if(cover!=null&&!cover.isBlank()&&(cover.length()>1500||!cover.startsWith("https://")&&!cover.startsWith("/images/")))throw ApiException.invalid("Invalid decorative cover URL");
        repo.support().db.update("UPDATE science_resources SET catalog_kind=?,sort_order=?,featured=?,catalog_config=?,lock_version=lock_version+1 WHERE id=?",input.catalogKind(),input.sortOrder(),input.featured(),data.encoded(map("nonMedicalTags",tags,"decorativeCoverUrl",cover,"decorativeCoverConfirmedNonMedical",input.decorativeCoverConfirmedNonMedical())),resource);repo.support().audit(actor,"SCIENCE_CATALOG_CONFIGURE","SCIENCE",resource);repo.support().db.update("UPDATE sys_audit_logs SET summary=JSON_OBJECT('basis',?,'kind',?,'sortOrder',?,'featured',?,'nonMedicalTags',CAST(? AS JSON),'decorativeCoverUrl',?) WHERE actor_id=? AND action='SCIENCE_CATALOG_CONFIGURE' AND object_type='SCIENCE' AND object_key=? ORDER BY id DESC LIMIT 1",input.basis(),input.catalogKind(),input.sortOrder(),input.featured(),data.encoded(tags),cover,actor,Long.toString(resource));return repo.view(actor,resource);
    }

}
