package cn.tcm.platform.source.infrastructure;

import cn.tcm.platform.source.domain.SourceProcessing;

import cn.tcm.platform.common.ApiException;
import org.springframework.stereotype.Service;
import java.util.*;
import static cn.tcm.platform.source.infrastructure.SourceRows.*;

/** Technical immutable products. Callers must authorize their own business object first. */
@Service
public class ReadingProductAccess {
    public static final String VERSION="deterministic-v2/schema-2/isolated-v2";
    private final cn.tcm.platform.content.ContentSupport access;private final SourceReadingData data;
    public ReadingProductAccess(cn.tcm.platform.content.ContentSupport access,SourceReadingData data){this.access=access;this.data=data;}
    public Map<String,Object> original(SourceProcessing.Lease lease){
        var rows=lease.scienceRevisionId()==null
            ?access.db.queryForList("SELECT f.* FROM file_objects f JOIN source_documents d ON d.file_id=f.id WHERE d.id=?",lease.documentId())
            :access.db.queryForList("SELECT f.* FROM file_objects f JOIN file_processing_products p ON p.file_id=f.id JOIN science_revision_processing b ON b.product_id=p.id AND b.file_id=f.id WHERE b.revision_id=? AND p.id=? AND p.file_sha256=f.sha256 AND p.processor_version=?",lease.scienceRevisionId(),lease.productId(),VERSION);
        if(rows.isEmpty())throw ApiException.missing();return rows.get(0);
    }
    /** Must be called with the science resource row locked, after ownership/submit checks. */
    public Map<String,Object> start(long revision,long file){
        var existing=access.db.queryForList("SELECT p.*,j.id AS job_id FROM science_revision_processing b JOIN file_processing_products p ON p.id=b.product_id LEFT JOIN async_jobs j ON j.science_revision_id=b.revision_id AND j.file_product_id=p.id WHERE b.revision_id=? ORDER BY j.id DESC LIMIT 1",revision);
        if(!existing.isEmpty())return map("productId",id(existing.get(0).get("id")),"jobId",id(existing.get(0).get("job_id")),"status",existing.get(0).get("status"));
        var f=access.db.queryForMap("SELECT * FROM file_objects WHERE id=?",file);
        var reuse=access.db.queryForList("SELECT p.id FROM file_processing_products p JOIN source_reading_editions e ON e.id=p.reading_edition_id WHERE p.file_id=? AND p.file_sha256=? AND p.processor_version=? AND p.status='SUCCEEDED' AND e.status='READY' AND e.file_sha256=p.file_sha256 ORDER BY p.id LIMIT 1",file,f.get("sha256"),VERSION);
        // Controlled compatibility adapter: only exact V2 immutable products from this original.
        if(reuse.isEmpty()){
            var editions=access.db.queryForList("SELECT e.id FROM source_reading_editions e JOIN source_documents d ON d.id=e.document_id WHERE d.file_id=? AND e.file_sha256=? AND e.schema_version=2 AND e.parser_name='deterministic-v2' AND e.status='READY' AND e.overall_outcome IN ('SUCCEEDED','PARTIAL_SUCCESS') ORDER BY e.id LIMIT 1",file,f.get("sha256"));
            if(!editions.isEmpty()){
                access.db.update("INSERT INTO file_processing_products(file_id,file_sha256,processor_version,status,reading_edition_id) VALUES(?,?,?,'SUCCEEDED',?) ON DUPLICATE KEY UPDATE id=id",file,f.get("sha256"),VERSION,editions.get(0).get("id"));
                reuse=access.db.queryForList("SELECT id FROM file_processing_products WHERE reading_edition_id=? AND file_id=? AND file_sha256=? AND processor_version=? AND status='SUCCEEDED'",editions.get(0).get("id"),file,f.get("sha256"),VERSION);
            }
        }
        long product=reuse.isEmpty()?access.insert("INSERT INTO file_processing_products(file_id,file_sha256,processor_version) VALUES(?,?,?)",file,f.get("sha256"),VERSION):((Number)reuse.get(0).get("id")).longValue();
        access.db.update("INSERT INTO science_revision_processing(revision_id,file_id,product_id) VALUES(?,?,?)",revision,file,product);
        if(!reuse.isEmpty())return map("productId",Long.toString(product),"jobId",null,"status","SUCCEEDED");
        long job=access.insert("INSERT INTO async_jobs(job_type,idempotency_key,science_revision_id,file_product_id,payload) VALUES('SCIENCE_PROCESS',?,?,?,JSON_OBJECT('processorVersion',?))","science-process:"+revision,revision,product,VERSION);
        return map("productId",Long.toString(product),"jobId",Long.toString(job),"status","QUEUED");
    }
    public boolean eligible(long revision,long product){
        return access.db.queryForObject("SELECT COUNT(*) FROM science_revisions v JOIN science_resources r ON r.id=v.resource_id AND r.current_revision_id=v.id JOIN science_revision_processing b ON b.revision_id=v.id AND b.file_id=v.file_id JOIN file_processing_products p ON p.id=b.product_id AND p.file_id=v.file_id JOIN file_objects f ON f.id=p.file_id WHERE v.id=? AND p.id=? AND v.review_state='DRAFT' AND p.status IN ('QUEUED','RUNNING','FAILED') AND p.file_sha256=f.sha256 AND p.processor_version=?",Long.class,revision,product,VERSION)==1;
    }
    public Map<String,Object> edition(long revision){
        var rows=access.db.queryForList("SELECT e.* FROM science_revision_processing b JOIN file_processing_products p ON p.id=b.product_id AND p.file_id=b.file_id JOIN file_objects f ON f.id=p.file_id JOIN source_reading_editions e ON e.id=p.reading_edition_id WHERE b.revision_id=? AND p.status='SUCCEEDED' AND p.processor_version=? AND p.file_sha256=f.sha256 AND e.file_sha256=f.sha256 AND e.status='READY'",revision,VERSION);
        if(rows.isEmpty())throw ApiException.conflict("科普阅读版本尚未完成处理");return rows.get(0);
    }
    public List<Map<String,Object>> units(long edition){return access.db.queryForList("SELECT * FROM source_reading_units WHERE edition_id=? ORDER BY unit_no",edition).stream().map(this::unitView).toList();}
    public Map<String,Object> unitView(Map<String,Object> u){return map("id",id(u.get("id")),"editionId",id(u.get("edition_id")),"unitNo",u.get("unit_no"),"unitType",u.get("unit_type"),"title",u.get("title"),"pageNumber",u.get("page_number"),"capabilities",data.decoded(u.get("capabilities"),Map.of()),"availableReadingModes",data.decoded(u.get("reading_modes"),List.of()),"warnings",data.decoded(u.get("warnings"),List.of()),"previewRef",u.get("preview_ref"));}
    public Map<String,Object> unit(long edition,long unit,String mode){
        var rows=access.db.queryForList("SELECT * FROM source_reading_units WHERE edition_id=? AND id=?",edition,unit);if(rows.isEmpty())throw ApiException.missing();var u=rows.get(0);
        if(mode!=null){boolean found=false;for(var m:data.tree(u.get("reading_modes")))if(mode.equals(m.asText()))found=true;if(!found)throw ApiException.invalid("当前单元不支持该阅读模式");}
        var out=unitView(u);out.put("nodes",data.decoded(u.get("nodes"),List.of()));out.put("blocks",access.db.queryForList("SELECT * FROM source_reading_blocks WHERE unit_id=? AND edition_id=? ORDER BY block_no",unit,edition).stream().map(b->map("id",id(b.get("id")),"localId",b.get("local_id"),"blockNo",b.get("block_no"),"text",b.get("body"))).toList());return out;
    }
}
