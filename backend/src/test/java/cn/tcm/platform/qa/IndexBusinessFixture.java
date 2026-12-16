package cn.tcm.platform.qa;

import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.qa.application.*;
import cn.tcm.platform.qa.infrastructure.*;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.*;

@SpringBootTest(properties={"tcm.jobs.enabled=false","tcm.index.jobs-enabled=false","tcm.index.redis.namespace=q1-batch-three","tcm.index.redis.cache-enabled=false","tcm.index.redis.streams-enabled=false"})
@Transactional
abstract class IndexBusinessFixture {
    @Autowired JdbcTemplate db; @Autowired ObjectMapper json; @Autowired IndexManifestService manifests;
    @Autowired IndexTargetService targets; @Autowired IndexEvents events; @Autowired IndexRepository ledger;
    @Autowired IndexLegacyJobs legacy; @Autowired PlatformTransactionManager manager;
    long generation,target;
    static final long OWNER=81001,RESOURCE=81002,REVISION=81003,DOCUMENT=81004;
    @BeforeAll static void guard(){String s=System.getenv("TCM_QA_TEST_SCHEMA");if(s==null||!s.matches("qa_q0_[a-f0-9]{32}"))throw new IllegalStateException("Use UUID isolation wrapper");}
    @BeforeEach void fixture()throws Exception {
        db.update("INSERT INTO sys_users(id,username,password_hash,nickname) VALUES(81001,'q1_fixture','unused','q0')");
        db.update("INSERT INTO content_resources(id,resource_type,owner_id) VALUES(81002,'KNOWLEDGE',81001)");
        db.update("INSERT INTO knowledge_entries(resource_id,knowledge_type,canonical_name) VALUES(81002,'CONCEPT','q1-source')");
        db.update("INSERT INTO content_revisions(id,resource_id,version_no,title,body,created_by,revision_state) VALUES(81003,81002,1,'q0','synthetic',81001,'APPROVED')");
        db.update("UPDATE content_resources SET published_revision_id=81003,visibility_status='PUBLISHED' WHERE id=81002");
        db.update("INSERT INTO source_documents(id,title,source_type,source_url,submitted_by,review_state,rights_status,license_type,copyright_source,authorization_scope,quote_display_allowed,rag_use_allowed,approved_use) VALUES(81004,'q0','BOOK','https://example.org/q0',81001,'APPROVED','DECLARED','AUTHORIZED','fixture','fixture',1,1,'TEXT_CITABLE')");
        db.update("INSERT INTO document_parse_runs(id,document_id,parse_version,parser_name,status) VALUES(81005,81004,1,'fixture','SUCCEEDED')");
        db.update("INSERT INTO source_reading_editions(id,document_id,parse_run_id,processing_run_id,parser_name,schema_version,reading_version_no,format,file_sha256,capabilities,reading_modes,stage_results,metadata,outline,warnings) VALUES(81006,81004,81005,81005,'fixture',2,1,'TXT',REPEAT('a',64),'{\"preciseCitationSupported\":true}','[]','{}','{}','[]','[]')");
        db.update("INSERT INTO source_reading_units(id,edition_id,unit_no,unit_type,title,nodes,capabilities,reading_modes,warnings) VALUES(81007,81006,1,'TEXT_SECTION','fixture','[]','{\"preciseCitationSupported\":true}','[]','[]')");
        db.update("INSERT INTO source_reading_blocks(id,edition_id,unit_id,block_no,local_id,body,content_hash) VALUES(81008,81006,81007,1,'p1','合成测试',SHA2('合成测试',256))");
        db.update("UPDATE source_documents SET reviewed_reading_edition_id=81006,reviewed_parse_run_id=81005,approved_coverage='{\"unitIds\":[\"81007\"]}' WHERE id=81004");
        db.update("INSERT INTO revision_evidence(id,revision_id,document_id,location_label,quote_text,parse_run_id,reading_edition_id,locator,quote_hash) VALUES(81009,81003,81004,'fixture','合成测试',81005,81006,'{\"schemaVersion\":2,\"editionId\":\"81006\",\"ranges\":[{\"blockId\":\"81008\",\"unitId\":\"81007\",\"localId\":\"p1\",\"start\":0,\"end\":4}]}',SHA2('合成测试',256))");
        db.update("INSERT INTO knowledge_revision_names(revision_id,knowledge_type,canonical_name) VALUES(81003,'CONCEPT','固定名称')");
        db.update("INSERT INTO knowledge_revision_aliases(revision_id,alias) VALUES(81003,'固定别名')");
    }
    @Autowired cn.tcm.platform.content.ReviewService reviews;
    void publishWithIndependentReviewer(){
        db.update("INSERT INTO sys_users(id,username,password_hash,nickname) VALUES(81031,'q1_reviewer','unused','reviewer')");
        db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT 81031,id FROM sys_roles WHERE code IN ('LEARNER','PROFESSIONAL_REVIEWER')");
        db.update("UPDATE content_resources SET published_revision_id=NULL,visibility_status='DRAFT' WHERE id=?",RESOURCE);
        db.update("UPDATE content_revisions SET category_id=(SELECT id FROM content_categories WHERE code='kdir-concept-01'),revision_state='IN_REVIEW',submitted_at=UTC_TIMESTAMP(3) WHERE id=?",REVISION);
        db.update("INSERT INTO review_tasks(revision_id,submitted_by) VALUES(?,?)",REVISION,OWNER);
        long task=scalar("SELECT id FROM review_tasks WHERE revision_id=?",REVISION);
        cn.tcm.platform.ProfessionalReviewFixtures.task(db,81031,task);
        int version=Math.toIntExact(scalar("SELECT lock_version FROM review_tasks WHERE id=?",task));
        reviews.decide(81031,task,new cn.tcm.platform.content.ReviewDtos.Decision(version,"APPROVED","synthetic evidence reviewed"));
        org.assertj.core.api.Assertions.assertThat(scalar("SELECT published_revision_id FROM content_resources WHERE id=?",RESOURCE)).isEqualTo(REVISION);
    }
    long scalar(String sql,Object...args){return Objects.requireNonNull(db.queryForObject(sql,Long.class,args));}
    void generation()throws Exception {
        generation=ledger.createGeneration("g_"+UUID.randomUUID().toString().replace("-",""),json.readTree("{\"contractVersion\":2,\"namespace\":\"q1-batch-three\",\"providerCode\":\"synthetic\",\"embeddingModel\":\"synthetic\",\"embeddingDimensions\":1024,\"embeddingDistance\":\"cosine\",\"chunkVersion\":\"v2\",\"factTemplateVersion\":\"v2\",\"graphProjectionVersion\":\"v2\"}"));
        target=ledger.createTarget(generation,RESOURCE,REVISION);
    }
    void relation(String type){
        db.update("INSERT INTO content_resources(id,resource_type,owner_id) VALUES(81012,'KNOWLEDGE',81001)");
        db.update("INSERT INTO knowledge_entries(resource_id,knowledge_type,canonical_name) VALUES(81012,'HERB','target')");
        db.update("INSERT INTO content_revisions(id,resource_id,version_no,title,body,created_by,revision_state) VALUES(81013,81012,1,'target','target',81001,'APPROVED')");
        db.update("INSERT INTO knowledge_revision_names(revision_id,knowledge_type,canonical_name) VALUES(81013,'HERB','固定端点')");
        db.update("UPDATE content_resources SET published_revision_id=81013,visibility_status='PUBLISHED' WHERE id=81012");
        db.update("INSERT INTO revision_evidence(id,revision_id,document_id,location_label,quote_text,parse_run_id,reading_edition_id,locator,quote_hash) SELECT 81019,81013,document_id,location_label,quote_text,parse_run_id,reading_edition_id,locator,quote_hash FROM revision_evidence WHERE id=81009");
        db.update("INSERT INTO knowledge_relations(source_resource_id,source_revision_id,target_resource_id,target_revision_id,relation_type,evidence_id) VALUES(81002,81003,81012,81013,?,81009)",type);
    }
    JsonNode context(String channel){return json.createObjectNode().put("contractVersion",2).put("jobId","1").put("attemptNo",1).put("generation","fixture").put("artifactId","1").put("channel",channel).put("configHash","a".repeat(64));}
}
