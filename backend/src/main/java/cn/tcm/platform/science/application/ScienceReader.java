package cn.tcm.platform.science.application;

import cn.tcm.platform.science.infrastructure.ScienceRepository;
import cn.tcm.platform.science.infrastructure.ScienceVisibility;
import cn.tcm.platform.source.application.SourceFiles;
import cn.tcm.platform.source.infrastructure.ReadingProductAccess;
import cn.tcm.platform.source.infrastructure.SourceReadingData;

import cn.tcm.platform.common.*;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;
import static cn.tcm.platform.source.application.SourceReader.positive;

@Service
public class ScienceReader {
    private final ScienceRepository repo;private final ReadingProductAccess products;private final SourceReadingData data;private final SourceFiles files;
    public ScienceReader(ScienceRepository repo,ReadingProductAccess products,SourceReadingData data,SourceFiles files){this.repo=repo;this.products=products;this.data=data;this.files=files;}
    private Map<String,Object> edition(long actor,long resource,Long revision){var v=repo.readable(actor,resource,revision,false);return products.edition(number(v.get("id")));}
    public Map<String,Object> reader(long actor,long resource,Long revision){
        var v=repo.readable(actor,resource,revision,false);var e=products.edition(number(v.get("id")));long eid=number(e.get("id"));
        return map("resourceId",Long.toString(resource),"revisionId",sid(v.get("id")),"edition",map("id",sid(e.get("id")),"format",e.get("format"),"layoutMode",e.get("layout_mode"),"capabilities",data.decoded(e.get("capabilities"),Map.of()),"availableReadingModes",data.decoded(e.get("reading_modes"),List.of()),"warnings",data.decoded(e.get("warnings"),List.of()),"overallOutcome",e.get("overall_outcome")),"outline",data.decoded(e.get("outline"),List.of()),"units",products.units(eid),"assets",repo.support().db.queryForList("SELECT id,asset_ref,mime_type FROM source_reading_assets WHERE edition_id=? AND mime_type IN ('image/png','image/jpeg')",eid).stream().map(a->map("id",sid(a.get("id")),"ref",a.get("asset_ref"),"mimeType",a.get("mime_type"))).toList(),"progress",progress(actor,resource,number(v.get("id"))));
    }
    public Map<String,Object> unit(long actor,long resource,Long revision,long unit,String mode){return products.unit(number(edition(actor,resource,revision).get("id")),unit,mode);}
    public Map<String,Object> asset(long actor,long resource,Long revision,long asset){return repo.support().row("SELECT * FROM source_reading_assets WHERE edition_id=? AND id=? AND mime_type IN ('image/png','image/jpeg')",edition(actor,resource,revision).get("id"),asset);}
    public SourceFiles.OriginalInput original(long actor,long resource,Long revision){var v=repo.readable(actor,resource,revision,true);var f=repo.support().row("SELECT f.* FROM file_objects f WHERE id=?",v.get("file_id"));var names=repo.support().db.queryForList("SELECT original_name FROM file_upload_grants WHERE file_id=? AND user_id=?",String.class,v.get("file_id"),actor);f.put("original_name",names.isEmpty()?"science-document":names.get(0));return files.openOriginal(f);}
    public SourceFiles.OriginalInput preview(long actor,long resource,Long revision){
        var v=repo.readable(actor,resource,revision,false);var e=products.edition(number(v.get("id")));
        if(!"PDF".equalsIgnoreCase(Objects.toString(e.get("format"),"")))throw ApiException.missing();
        var f=repo.support().row("SELECT * FROM file_objects WHERE id=?",v.get("file_id"));f.put("original_name","science-preview.pdf");return files.openOriginal(f);
    }
    public List<Map<String,Object>> recent(long actor, int limit) {
        if (limit < 1 || limit > 50) throw ApiException.invalid("阅读记录数量应在 1 到 50 之间");
        String query = """
            SELECT r.id, v.id revision_id, v.title, u.title unit_title, u.unit_no, p.updated_at
            FROM science_reading_progress p
            JOIN science_revisions v ON v.id=p.revision_id
            JOIN science_resources r ON r.id=v.resource_id
            JOIN science_revision_processing b ON b.revision_id=v.id
            JOIN file_processing_products fp ON fp.id=b.product_id AND fp.file_id=b.file_id
            JOIN file_objects f ON f.id=fp.file_id
            JOIN source_reading_editions e ON e.id=p.edition_id AND e.id=fp.reading_edition_id
            JOIN source_reading_units u ON u.id=p.unit_id AND u.edition_id=e.id
            WHERE p.user_id=? AND fp.status='SUCCEEDED' AND fp.processor_version=?
              AND fp.file_sha256=f.sha256 AND e.file_sha256=f.sha256 AND e.status='READY'
              AND JSON_EXTRACT(v.rights,'$.publicReadingAllowed')=CAST('true' AS JSON)
              AND """ + " " + ScienceVisibility.publicSql("r","v") +
            " ORDER BY p.updated_at DESC,p.revision_id DESC LIMIT ?";
        return repo.support().db.queryForList(query,actor,ReadingProductAccess.VERSION,limit).stream()
            .map(row -> map("id",sid(row.get("id")), "revisionId",sid(row.get("revision_id")),
                "title",row.get("title"), "unitTitle",row.get("unit_title"), "unitNo",row.get("unit_no"),
                "updatedAt",utc(row.get("updated_at")))).toList();
    }

    public Map<String,Object> progress(long actor,long resource,Long revision){
        var v=repo.readable(actor,resource,revision,false);var e=products.edition(number(v.get("id")));
        var rows=repo.support().db.queryForList("SELECT * FROM science_reading_progress WHERE user_id=? AND revision_id=? AND edition_id=?",actor,v.get("id"),e.get("id"));
        if(rows.isEmpty())return null;var p=rows.get(0);return map("revisionId",sid(v.get("id")),"editionId",sid(e.get("id")),"unitId",sid(p.get("unit_id")),"blockId",sid(p.get("block_id")),"offset",p.get("text_offset"),"pageNumber",p.get("page_number"),"fontSize",p.get("font_size"),"readingMode",p.get("reading_mode"),"lockVersion",p.get("lock_version"));
    }
    @Transactional public Map<String,Object> saveProgress(long actor,long resource,Long revision,JsonNode input){
        var v=repo.readable(actor,resource,revision,false);var e=products.edition(number(v.get("id")));long eid=number(e.get("id")),uid=positive(input,"unitId");
        if(positive(input,"editionId")!=eid)throw ApiException.invalid("阅读版本不属于该科普修订");
        var u=products.unit(eid,uid,input.path("readingMode").asText(null));int offset=input.path("offset").asInt(0),font=input.path("fontSize").asInt(18);
        if(offset<0||font<14||font>32)throw ApiException.invalid("阅读位置或字号无效");Long bid=input.hasNonNull("blockId")?positive(input,"blockId"):null;
        if(bid!=null){var b=repo.support().db.queryForList("SELECT body FROM source_reading_blocks WHERE edition_id=? AND unit_id=? AND id=?",String.class,eid,uid,bid);if(b.isEmpty()||offset>b.get(0).codePointCount(0,b.get(0).length()))throw ApiException.invalid("原文位置无效");}else if(offset!=0)throw ApiException.invalid("文字位置须指定原文块");
        Integer page=input.hasNonNull("pageNumber")?input.path("pageNumber").asInt():null;if(page!=null&&!Objects.equals(page,u.get("pageNumber")))throw ApiException.invalid("页码不属于当前单元");
        String mode=input.path("readingMode").asText(null);if(mode==null){var modes=(List<?>)u.get("availableReadingModes");if(modes.isEmpty())throw ApiException.invalid("无可用阅读模式");mode=modes.get(0).toString();}
        repo.support().row("SELECT id FROM sys_users WHERE id=? FOR UPDATE",actor);var rows=repo.support().db.queryForList("SELECT lock_version FROM science_reading_progress WHERE user_id=? AND revision_id=? AND edition_id=? FOR UPDATE",actor,v.get("id"),eid);
        if(rows.isEmpty()){
            if(input.hasNonNull("expectedVersion")&&input.path("expectedVersion").asInt()!=0)throw ApiException.conflict("阅读进度版本已变化");
            repo.support().db.update("INSERT INTO science_reading_progress(user_id,revision_id,edition_id,unit_id,block_id,text_offset,page_number,font_size,reading_mode,updated_at,lock_version) VALUES(?,?,?,?,?,?,?,?,?,UTC_TIMESTAMP(3),1)",actor,v.get("id"),eid,uid,bid,offset,page,font,mode);
        }else{
            if(!input.hasNonNull("expectedVersion")||input.path("expectedVersion").asInt()!=((Number)rows.get(0).get("lock_version")).intValue())throw ApiException.conflict("阅读进度已在其他窗口更新");
            repo.support().db.update("UPDATE science_reading_progress SET unit_id=?,block_id=?,text_offset=?,page_number=?,font_size=?,reading_mode=?,updated_at=UTC_TIMESTAMP(3),lock_version=lock_version+1 WHERE user_id=? AND revision_id=? AND edition_id=?",uid,bid,offset,page,font,mode,actor,v.get("id"),eid);
        }return progress(actor,resource,number(v.get("id")));
    }
}
