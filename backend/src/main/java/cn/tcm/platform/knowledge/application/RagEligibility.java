package cn.tcm.platform.knowledge.application;

import cn.tcm.platform.knowledge.domain.RagEvidenceSnapshot;
import cn.tcm.platform.knowledge.infrastructure.RagEvidenceRepository;
import cn.tcm.platform.source.application.SourceReader;
import cn.tcm.platform.source.application.SourceRights;
import cn.tcm.platform.source.infrastructure.SourceReadingData;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import java.util.*;

/** Strict RAG gate, deliberately separate from legacy-compatible public reading. */
@Service
public class RagEligibility {
    private final RagEvidenceRepository repository;private final SourceReader reader;private final SourceReadingData data;
    public RagEligibility(RagEvidenceRepository r,SourceReader reader,SourceReadingData data){repository=r;this.reader=reader;this.data=data;}
    private static long number(Object value){if(!(value instanceof Number n))throw reject("ANCHOR_INVALID");return n.longValue();}
    private static String id(Object value){return value==null?null:Long.toString(number(value));}
    private static IllegalStateException reject(String code){return new IllegalStateException(code);}

    @Transactional(readOnly=true,isolation=Isolation.READ_COMMITTED)
    public List<RagEvidenceSnapshot> require(long revision) {
        var resources=repository.resource(revision);
        if(resources.isEmpty())throw reject("RESOURCE_UNAVAILABLE");var resource=resources.get(0);
        if(!Objects.equals(id(resource.get("published_revision_id")),Long.toString(revision)))throw reject("RESOURCE_NOT_CURRENT");
        if(!"KNOWLEDGE".equals(resource.get("resource_type"))||!"PUBLISHED".equals(resource.get("visibility_status"))||!"APPROVED".equals(resource.get("revision_state"))||!"ACTIVE".equals(resource.get("owner_status")))throw reject("RESOURCE_UNAVAILABLE");
        var all=repository.evidence(revision);if(all.isEmpty())throw reject("ANCHOR_INVALID");
        var snapshots=new ArrayList<RagEvidenceSnapshot>();
        for(var e:all) {
            if(!"APPROVED".equals(e.get("review_state"))||!"ACTIVE".equals(e.get("availability")))throw reject("SOURCE_UNAVAILABLE");
            if(!"DECLARED".equals(e.get("rights_status"))||!SourceRights.flag(e.get("rag_use_allowed"))||!SourceRights.flag(e.get("quote_display_allowed"))||!"TEXT_CITABLE".equals(e.get("approved_use")))throw reject("RIGHTS_NOT_GRANTED");
            try {
                long document=number(e.get("document_id")),editionId=number(e.get("reading_edition_id"));
                if(!Objects.equals(e.get("reading_edition_id"),e.get("reviewed_reading_edition_id"))||!Objects.equals(e.get("parse_run_id"),e.get("reviewed_parse_run_id")))throw reject("ANCHOR_INVALID");
                var editions=repository.edition(document,editionId);if(editions.isEmpty())throw reject("ANCHOR_INVALID");var edition=editions.get(0);
                if(!Objects.equals(edition.get("parse_run_id"),e.get("parse_run_id"))||!data.tree(edition.get("capabilities")).path("preciseCitationSupported").asBoolean())throw reject("ANCHOR_INVALID");
                var locator=data.tree(e.get("locator"));
                if(locator.path("schemaVersion").asInt()!=2||!locator.path("editionId").asText().equals(Long.toString(editionId)))throw reject("ANCHOR_INVALID");
                var selection=reader.reconstruct(document,edition,locator.path("ranges"),Objects.toString(e.get("quote_text"),""));
                var canonical=data.tree(data.encoded(selection.locator()));
                if(!canonical.equals(locator)||!selection.hash().equals(e.get("quote_hash")))throw reject("ANCHOR_INVALID");
                var coverage=new HashSet<String>();for(var u:data.tree(e.get("approved_coverage")).path("unitIds"))coverage.add(u.asText());
                for(var r:canonical.path("ranges"))if(!coverage.contains(r.path("unitId").asText()))throw reject("ANCHOR_INVALID");
                snapshots.add(new RagEvidenceSnapshot(id(resource.get("id")),Long.toString(revision),id(e.get("id")),Long.toString(document),id(e.get("parse_run_id")),Long.toString(editionId),id(e.get("segment_id")),canonical,selection.quote(),selection.hash(),Objects.toString(resource.get("title"),""),((Number)e.get("lock_version")).intValue()));
            } catch(RuntimeException error){throw reject("ANCHOR_INVALID");}
        }
        return List.copyOf(snapshots);
    }

    /** Relation endpoints are fixed revisions and the cited evidence belongs to the source. */
    @Transactional(readOnly=true,isolation=Isolation.READ_COMMITTED)
    public List<RagEvidenceSnapshot> requireRelation(long sourceRevision,long targetRevision,long evidenceId) {
        var source=require(sourceRevision);
        if(source.stream().noneMatch(x->x.evidenceId().equals(Long.toString(evidenceId)))||!repository.relation(sourceRevision,targetRevision,evidenceId))throw reject("RELATION_TARGET_INVALID");
        try {require(targetRevision);}catch(IllegalStateException e){throw reject("RELATION_TARGET_INVALID");}
        return source;
    }

    /** Bounded candidate batch; every candidate is freshly checked, with no cross-request cache. */
    @Transactional(readOnly=true,isolation=Isolation.READ_COMMITTED)
    public Map<Long,List<RagEvidenceSnapshot>> eligible(Collection<Long> revisions) {
        if(revisions==null||revisions.size()>50||revisions.stream().anyMatch(x->x==null||x<=0))throw new IllegalArgumentException("Invalid candidate batch");
        var result=new LinkedHashMap<Long,List<RagEvidenceSnapshot>>();
        for(long revision:new TreeSet<>(revisions))try{result.put(revision,require(revision));}catch(IllegalStateException rejected){/* Ineligible candidates are excluded. */}
        return Collections.unmodifiableMap(result);
    }
}
