package cn.tcm.platform.knowledge.infrastructure;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.util.*;

@Repository
public class RagEvidenceRepository {
    private final JdbcTemplate db;
    public RagEvidenceRepository(JdbcTemplate db){this.db=db;}
    public List<Map<String,Object>> resource(long revision) {
        return db.queryForList("SELECT r.id,r.published_revision_id,r.visibility_status,r.resource_type,v.revision_state,u.status AS owner_status,v.title FROM content_revisions v JOIN content_resources r ON r.id=v.resource_id JOIN sys_users u ON u.id=r.owner_id WHERE v.id=?",revision);
    }
    public List<Map<String,Object>> evidence(long revision) {
        return db.queryForList("SELECT e.*,d.review_state,d.availability,d.rights_status,d.rag_use_allowed,d.quote_display_allowed,d.approved_use,d.reviewed_reading_edition_id,d.reviewed_parse_run_id,d.approved_coverage,d.lock_version FROM revision_evidence e JOIN source_documents d ON d.id=e.document_id WHERE e.revision_id=? ORDER BY e.id",revision);
    }
    public List<Map<String,Object>> edition(long document,long edition) {
        return db.queryForList("SELECT * FROM source_reading_editions WHERE id=? AND document_id=? AND status='READY'",edition,document);
    }
    public boolean relation(long source,long target,long evidence) {
        return db.queryForObject("SELECT (SELECT COUNT(*) FROM knowledge_relations WHERE source_revision_id=? AND target_revision_id=? AND evidence_id=?)+(SELECT COUNT(*) FROM formula_ingredients WHERE formula_revision_id=? AND herb_revision_id=? AND evidence_id=?)",Long.class,source,target,evidence,source,target,evidence)>0;
    }
}
