package cn.tcm.platform.qa;

import cn.tcm.platform.qa.domain.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class IndexSnapshotIntegrationTest extends IndexBusinessFixture {
    @Test void immutableNamesPreciseEvidenceNoSegmentAndIdempotentSnapshot()throws Exception {
        generation();db.update("UPDATE knowledge_entries SET canonical_name='可变名称' WHERE resource_id=81002");
        var candidate=manifests.prepare(REVISION);var m=candidate.manifest();
        assertThat(m.path("nodes").get(0).path("canonicalName").asText()).isEqualTo("固定名称");
        assertThat(m.path("chunks").get(0).get("segmentId").isNull()).isTrue();assertThat(m.path("facts").isEmpty()).isTrue();
        long id=targets.commit(target,1,candidate);assertThat(targets.commit(target,1,candidate)).isEqualTo(id);
        assertThat(scalar("SELECT COUNT(*) FROM rag_index_dependencies WHERE snapshot_id=?",id)).isEqualTo(3);
        assertThat(manifests.batches(candidate,context("VECTOR"))).hasSize(1);assertThat(manifests.batches(candidate,context("GRAPH"))).hasSize(1);
        ((com.fasterxml.jackson.databind.node.ArrayNode)candidate.manifest().path("chunks")).removeAll();assertThat(candidate.manifest().path("chunks").size()).isEqualTo(1);
    }
    @Test void sixKnowledgeTypesAndAllSixFactTypesUseTheSameFixedFacts()throws Exception {
        for(String type:java.util.List.of("CONCEPT","HERB","FORMULA","EFFECT","SYMPTOM","MERIDIAN")){
            db.update("UPDATE knowledge_revision_names SET knowledge_type=? WHERE revision_id=81003",type);assertThat(manifests.prepare(REVISION).manifest().path("nodes").get(0).path("knowledgeType").asText()).isEqualTo(type);
        }
        db.update("UPDATE knowledge_revision_names SET knowledge_type='FORMULA' WHERE revision_id=81003");relation("RELATED_TO");
        for(String type:java.util.List.of("HAS_EFFECT","INDICATED_FOR","ENTERS_MERIDIAN","COMPATIBLE_WITH"))db.update("INSERT INTO knowledge_relations(source_resource_id,source_revision_id,target_resource_id,target_revision_id,relation_type,evidence_id) VALUES(81002,81003,81012,81013,?,81009)",type);
        db.update("INSERT INTO formula_ingredients(formula_resource_id,formula_revision_id,herb_resource_id,herb_revision_id,evidence_id,role,dose_text) VALUES(81002,81003,81012,81013,81009,'JUN','合成剂量')");
        var c=manifests.prepare(REVISION);assertThat(c.manifest().path("facts").size()).isEqualTo(6);
        var v=manifests.batches(c,context("VECTOR")).get(0).value();var g=manifests.batches(c,context("GRAPH")).get(0).value();
        assertThat(v.path("facts")).isEqualTo(g.path("facts"));assertThat(v.path("factHash")).isEqualTo(g.path("factHash"));
        assertThat(v.path("chunks").findValuesAsText("text")).anyMatch(s->s.contains("合成剂量"));
        var export=json.createObjectNode();export.set("manifest",c.manifest());export.set("requests",json.valueToTree(java.util.List.of(v,g)));
        var exportPath=java.nio.file.Path.of("../runtime/q1-batch-three/generated-upserts.json");java.nio.file.Files.createDirectories(exportPath.getParent());java.nio.file.Files.writeString(exportPath,IndexManifest.canonical(export),java.nio.charset.StandardCharsets.UTF_8);
        db.update("UPDATE knowledge_revision_names SET knowledge_type='MERIDIAN' WHERE revision_id=81003");assertThat(manifests.prepare(REVISION).manifest().path("facts").size()).isEqualTo(5);db.update("UPDATE knowledge_revision_names SET knowledge_type='FORMULA' WHERE revision_id=81003");
        db.update("UPDATE content_resources SET visibility_status='SUSPENDED' WHERE id=81012");var excluded=manifests.prepare(REVISION);
        assertThat(excluded.manifest().path("facts").isEmpty()).isTrue();assertThat(excluded.manifest().path("chunks").size()).isEqualTo(1);assertThat(excluded.manifest().path("excludedFacts").size()).isEqualTo(6);
        assertThat(excluded.dependencies()).anyMatch(d->d.kind().equals("RESOURCE")&&d.object()==81012);
    }
    @Test void emojiOverlapAndCrossRangeLocatorsReconstructRatherThanReuseParent()throws Exception {
        String text="中😀".repeat(500);db.update("UPDATE source_reading_blocks SET body=? WHERE id=81008",text);
        db.update("UPDATE revision_evidence SET quote_text=?,quote_hash=?,locator=JSON_SET(locator,'$.ranges[0].end',1000) WHERE id=81009",text,IndexManifest.textHash(text));
        var c=manifests.prepare(REVISION);var chunks=c.manifest().path("chunks");assertThat(chunks.size()).isEqualTo(2);
        assertThat(chunks.get(0).path("quoteText").asText().codePointCount(0,chunks.get(0).path("quoteText").asText().length())).isEqualTo(800);
        assertThat(chunks.get(1).path("locator").path("ranges").get(0).path("start").asInt()).isEqualTo(720);
        assertThat(chunks.get(0).path("quoteHash")).isNotEqualTo(chunks.get(0).path("parentQuoteHash"));
        db.update("INSERT INTO source_reading_blocks(id,edition_id,unit_id,block_no,local_id,body,content_hash) VALUES(81010,81006,81007,2,'p2','后段',SHA2('后段',256))");
        var locator=chunks.get(0).path("locator").deepCopy();((com.fasterxml.jackson.databind.node.ObjectNode)locator.path("ranges").get(0)).put("start",995).put("end",1000);
        ((com.fasterxml.jackson.databind.node.ArrayNode)locator.path("ranges")).add(json.createObjectNode().put("blockId","81010").put("unitId","81007").put("localId","p2").put("start",0).put("end",2));
        String quote=text.substring(text.offsetByCodePoints(0,995))+"\n后段";db.update("UPDATE revision_evidence SET quote_text=?,quote_hash=?,locator=? WHERE id=81009",quote,IndexManifest.textHash(quote),json.writeValueAsString(locator));
        assertThat(manifests.prepare(REVISION).manifest().path("chunks").get(0).path("quoteText").asText()).isEqualTo(quote);
        db.update("UPDATE source_reading_blocks SET body=? WHERE id=81010","后".repeat(400));
        ((com.fasterxml.jackson.databind.node.ObjectNode)locator.path("ranges").get(0)).put("start",0).put("end",720);
        ((com.fasterxml.jackson.databind.node.ObjectNode)locator.path("ranges").get(1)).put("end",400);
        quote=text.substring(0,text.offsetByCodePoints(0,720))+"\n"+"后".repeat(400);
        db.update("UPDATE revision_evidence SET quote_text=?,quote_hash=?,locator=? WHERE id=81009",quote,IndexManifest.textHash(quote),json.writeValueAsString(locator));
        var split=manifests.prepare(REVISION).manifest().path("chunks");String left=split.get(0).path("quoteText").asText(),right=split.get(1).path("quoteText").asText();
        assertThat(left.codePointCount(0,left.length())).isEqualTo(799);assertThat(left.substring(left.offsetByCodePoints(0,719))).isEqualTo(right.substring(0,right.offsetByCodePoints(0,80)));
    }
    @Test void rejectsWholeSourceWhenAnyEvidenceFailsAndStaleCandidateNeverBinds()throws Exception {
        generation();var c=manifests.prepare(REVISION);db.update("UPDATE source_documents SET rag_use_allowed=0,lock_version=lock_version+1 WHERE id=81004");
        assertThatThrownBy(()->targets.commit(target,1,c)).hasMessage("SNAPSHOT_STALE");assertThat(scalar("SELECT COUNT(*) FROM rag_index_snapshots WHERE target_id=?",target)).isZero();
        assertThatThrownBy(()->manifests.prepare(REVISION)).hasMessage("RIGHTS_NOT_GRANTED");
        db.update("UPDATE source_documents SET rag_use_allowed=1 WHERE id=81004");
        db.update("INSERT INTO revision_evidence(revision_id,document_id,location_label,quote_text) VALUES(81003,81004,'bad','bad')");
        assertThatThrownBy(()->manifests.prepare(REVISION)).hasMessage("ANCHOR_INVALID");
    }
    @Test void sourceOwnerVersionAndTargetEpochChangesAreFenced()throws Exception {
        generation();var c=manifests.prepare(REVISION);events.resourceChanged(RESOURCE,"new-epoch");
        assertThatThrownBy(()->targets.commit(target,1,c)).hasMessage("SNAPSHOT_STALE");
        db.update("UPDATE sys_users SET status='DISABLED' WHERE id=81001");assertThatThrownBy(()->manifests.prepare(REVISION)).hasMessage("RESOURCE_UNAVAILABLE");
        db.update("UPDATE sys_users SET status='ACTIVE' WHERE id=81001");db.update("UPDATE content_resources SET published_revision_id=NULL,visibility_status='DRAFT' WHERE id=81002");assertThatThrownBy(()->manifests.prepare(REVISION)).hasMessage("RESOURCE_NOT_CURRENT");
    }
    @Test void batchesSplitAt64ChunksWithoutLosingOrDuplicatingUniqueFacts()throws Exception {
        // Distinct evidence IDs deliberately repeat the same exact supported quote.
        for(int i=0;i<70;i++)db.update("INSERT INTO revision_evidence(revision_id,document_id,location_label,quote_text,parse_run_id,reading_edition_id,locator,quote_hash) SELECT revision_id,document_id,CONCAT('fixture',?),quote_text,parse_run_id,reading_edition_id,locator,quote_hash FROM revision_evidence WHERE id=81009",i);
        var c=manifests.prepare(REVISION);var batches=manifests.batches(c,context("GRAPH"));assertThat(batches).hasSize(2);
        assertThat(batches.stream().mapToInt(b->b.value().path("chunks").size()).sum()).isEqualTo(71);
        assertThat(batches.get(0).value().path("nodes").size()).isEqualTo(1);
    }
    @Test void encodedByteBudgetSplitsBeforeCountBudgetAndOversizedSnapshotFailsWithoutTruncation()throws Exception {
        relation("RELATED_TO");String quote="\"".repeat(20000);db.update("UPDATE source_reading_blocks SET body=? WHERE id=81008",quote);
        db.update("UPDATE revision_evidence SET quote_text=?,quote_hash=?,locator=JSON_SET(locator,'$.ranges[0].end',20000) WHERE id IN (81009,81019)",quote,IndexManifest.textHash(quote));
        var real=manifests.prepare(REVISION);var m=real.manifest();var onlyFacts=json.createArrayNode();com.fasterxml.jackson.databind.JsonNode factChunk=null;
        for(var c:m.path("chunks"))if(c.path("kind").asText().equals("FACT"))factChunk=c;
        for(int i=0;i<64;i++){var c=(com.fasterxml.jackson.databind.node.ObjectNode)factChunk.deepCopy();c.put("chunkKey","budget_"+i);onlyFacts.add(c);}
        ((com.fasterxml.jackson.databind.node.ObjectNode)m).set("chunks",onlyFacts);
        var batches=manifests.batches(new cn.tcm.platform.qa.application.IndexManifestService.Candidate(REVISION,m,real.dependencies()),context("GRAPH"));
        assertThat(batches.size()).isGreaterThan(1);for(var batch:batches)assertThat(IndexManifest.canonical(batch.value()).getBytes(java.nio.charset.StandardCharsets.UTF_8).length).isLessThanOrEqualTo(2*1024*1024);
        // 140 full-length evidence anchors exceed the aggregate budget, below the chunk-count limit.
        quote="中".repeat(20000);db.update("UPDATE source_reading_blocks SET body=? WHERE id=81008",quote);db.update("UPDATE revision_evidence SET quote_text=?,quote_hash=? WHERE id IN (81009,81019)",quote,IndexManifest.textHash(quote));
        for(int i=0;i<140;i++)db.update("INSERT INTO revision_evidence(revision_id,document_id,location_label,quote_text,parse_run_id,reading_edition_id,locator,quote_hash) SELECT revision_id,document_id,CONCAT('budget',?),quote_text,parse_run_id,reading_edition_id,locator,quote_hash FROM revision_evidence WHERE id=81009",i);
        assertThatThrownBy(()->manifests.prepare(REVISION)).hasMessage("SNAPSHOT_LIMIT_EXCEEDED");assertThat(scalar("SELECT COUNT(*) FROM rag_index_snapshots")).isZero();
    }
    @Test void realPreparationRunsOutsideTransactionAndPersistsExclusionWithoutAWorker()throws Exception {
        generation();org.springframework.test.context.transaction.TestTransaction.flagForCommit();org.springframework.test.context.transaction.TestTransaction.end();
        try{
            long snapshot=targets.prepare(target,1);assertThat(snapshot).isPositive();
            var tx=new org.springframework.transaction.support.TransactionTemplate(manager);tx.executeWithoutResult(s->{db.update("UPDATE source_documents SET rag_use_allowed=0,lock_version=lock_version+1 WHERE id=81004");events.documentChanged(DOCUMENT,"committed-revocation");});
            assertThatThrownBy(()->targets.prepare(target,2)).hasMessage("RIGHTS_NOT_GRANTED");
            assertThat(db.queryForObject("SELECT state FROM rag_index_targets WHERE id=?",String.class,target)).isEqualTo("EXCLUDED");
            assertThat(scalar("SELECT COUNT(*) FROM async_jobs WHERE revision_id=81003 AND status IN ('QUEUED','RUNNING','RETRY_WAIT')")).isZero();
            tx.executeWithoutResult(s->{
                db.update("UPDATE source_documents SET rag_use_allowed=1,lock_version=lock_version+1 WHERE id=81004");
                String quote="中".repeat(20000);db.update("UPDATE source_reading_blocks SET body=? WHERE id=81008",quote);
                db.update("UPDATE revision_evidence SET quote_text=?,quote_hash=?,locator=JSON_SET(locator,'$.ranges[0].end',20000) WHERE id=81009",quote,IndexManifest.textHash(quote));
                for(int i=0;i<140;i++)db.update("INSERT INTO revision_evidence(revision_id,document_id,location_label,quote_text,parse_run_id,reading_edition_id,locator,quote_hash) SELECT revision_id,document_id,CONCAT('prepare-budget',?),quote_text,parse_run_id,reading_edition_id,locator,quote_hash FROM revision_evidence WHERE id=81009",i);
                events.documentChanged(DOCUMENT,"committed-restoration");
            });
            assertThatThrownBy(()->targets.prepare(target,3)).hasMessage("SNAPSHOT_LIMIT_EXCEEDED");
            var failed=db.queryForMap("SELECT state,last_error FROM rag_index_targets WHERE id=?",target);assertThat(failed.get("state")).isEqualTo("DIRTY");assertThat(failed.get("last_error")).isEqualTo("SNAPSHOT_LIMIT_EXCEEDED");
            assertThat(scalar("SELECT COUNT(*) FROM async_jobs WHERE revision_id=81003 AND status='DEAD' AND last_error='SNAPSHOT_LIMIT_EXCEEDED'")).isEqualTo(2);
            assertThat(scalar("SELECT COUNT(*) FROM rag_index_snapshots WHERE target_id=? AND target_epoch=3",target)).isZero();
        }finally{
            // Exact fixed fixture IDs, only inside the guarded UUID schema. The main DB is never selected.
            new org.springframework.transaction.support.TransactionTemplate(manager).executeWithoutResult(s->{
                db.update("UPDATE rag_index_targets SET state='DIRTY',desired_snapshot_id=NULL,vector_artifact_id=NULL,graph_artifact_id=NULL WHERE id=?",target);
                db.update("DELETE FROM rag_index_dependencies WHERE snapshot_id IN (SELECT id FROM rag_index_snapshots WHERE target_id=?)",target);db.update("DELETE FROM rag_index_snapshots WHERE target_id=?",target);db.update("DELETE FROM rag_index_targets WHERE id=?",target);db.update("DELETE FROM rag_index_generations WHERE id=?",generation);
                db.update("DELETE FROM rag_index_dispatches WHERE job_id IN (SELECT id FROM async_jobs WHERE revision_id=81003)");db.update("DELETE FROM async_jobs WHERE revision_id=81003");
                db.update("UPDATE content_resources SET published_revision_id=NULL,visibility_status='DRAFT' WHERE id=81002");db.update("DELETE FROM revision_evidence WHERE revision_id=81003");db.update("DELETE FROM knowledge_revision_aliases WHERE revision_id=81003");db.update("DELETE FROM knowledge_revision_names WHERE revision_id=81003");db.update("DELETE FROM knowledge_entries WHERE resource_id=81002");db.update("DELETE FROM content_revisions WHERE id=81003");db.update("DELETE FROM content_resources WHERE id=81002");
                db.update("UPDATE source_documents SET reviewed_reading_edition_id=NULL,reviewed_parse_run_id=NULL WHERE id=81004");db.update("DELETE FROM source_reading_blocks WHERE edition_id=81006");db.update("DELETE FROM source_reading_units WHERE edition_id=81006");db.update("DELETE FROM source_reading_editions WHERE id=81006");db.update("DELETE FROM document_parse_runs WHERE id=81005");db.update("DELETE FROM source_documents WHERE id=81004");db.update("DELETE FROM sys_users WHERE id=81001");
            });org.springframework.test.context.transaction.TestTransaction.start();
        }
    }
}
