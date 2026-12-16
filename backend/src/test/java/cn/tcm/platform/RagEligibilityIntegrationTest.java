package cn.tcm.platform;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.DynamicPropertyRegistry;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties={"tcm.jobs.enabled=false","spring.datasource.hikari.maximum-pool-size=3"}) @Transactional
@org.springframework.test.annotation.DirtiesContext(classMode=org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
class RagEligibilityIntegrationTest {
    static final String SCHEMA="rag_gate_"+UUID.randomUUID().toString().replace("-","");
    static String server;
    @DynamicPropertySource static void isolated(DynamicPropertyRegistry r)throws Exception {
        var runtime=java.nio.file.Path.of("../runtime").toRealPath();
        var state=new ObjectMapper().readTree(runtime.resolve("dev-mysql.json").toFile());
        if(!java.nio.file.Path.of(state.path("scratch").asText()).toRealPath().startsWith(runtime))throw new IllegalStateException("Foreign MySQL instance");
        int port=state.path("port").asInt();if(port<1024||port>65535)throw new IllegalStateException("Invalid test port");
        server="jdbc:mysql://127.0.0.1:"+port+"/";
        try(var c=java.sql.DriverManager.getConnection(server,"root","");var st=c.createStatement()){st.execute("CREATE DATABASE `"+SCHEMA+"` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");}
        r.add("spring.datasource.url",()->server+SCHEMA+"?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&characterEncoding=UTF-8");
        r.add("spring.datasource.username",()->"root");r.add("spring.datasource.password",()->"");
    }
    @AfterAll static void cleanup()throws Exception {
        if(server!=null&&SCHEMA.matches("rag_gate_[a-f0-9]{32}"))try(var c=java.sql.DriverManager.getConnection(server,"root","");var st=c.createStatement()){st.execute("DROP DATABASE `"+SCHEMA+"`");}
    }
    @Autowired JdbcTemplate db;
    @Autowired org.springframework.context.ApplicationContext context;
    Object service;
    @BeforeEach void data() throws Exception {
        Class<?> type;
        try {type=Class.forName("cn.tcm.platform.knowledge.application.RagEligibility");}
        catch(ClassNotFoundException e){fail("Strict RAG eligibility is not implemented");return;}
        service=context.getBean(type);
        db.update("INSERT INTO sys_users(id,username,password_hash,nickname) VALUES(81001,'q0_fixture','unused','q0')");
        db.update("INSERT INTO content_resources(id,resource_type,owner_id) VALUES(81002,'KNOWLEDGE',81001)");
        db.update("INSERT INTO knowledge_entries(resource_id,knowledge_type,canonical_name) VALUES(81002,'CONCEPT','q0-source')");
        db.update("INSERT INTO content_revisions(id,resource_id,version_no,title,body,created_by,revision_state) VALUES(81003,81002,1,'q0','synthetic',81001,'APPROVED')");
        db.update("UPDATE content_resources SET published_revision_id=81003,visibility_status='PUBLISHED' WHERE id=81002");
        db.update("INSERT INTO source_documents(id,title,source_type,source_url,submitted_by,review_state,rights_status,license_type,copyright_source,authorization_scope,quote_display_allowed,rag_use_allowed,approved_use) VALUES(81004,'q0','BOOK','https://example.org/q0',81001,'APPROVED','DECLARED','AUTHORIZED','fixture','fixture',1,1,'TEXT_CITABLE')");
        db.update("INSERT INTO document_parse_runs(id,document_id,parse_version,parser_name,status) VALUES(81005,81004,1,'fixture','SUCCEEDED')");
        db.update("INSERT INTO source_reading_editions(id,document_id,parse_run_id,processing_run_id,parser_name,schema_version,reading_version_no,format,file_sha256,capabilities,reading_modes,stage_results,metadata,outline,warnings) VALUES(81006,81004,81005,81005,'fixture',2,1,'TXT',REPEAT('a',64),'{\"preciseCitationSupported\":true}','[]','{}','{}','[]','[]')");
        db.update("INSERT INTO source_reading_units(id,edition_id,unit_no,unit_type,title,nodes,capabilities,reading_modes,warnings) VALUES(81007,81006,1,'TEXT_SECTION','fixture','[]','{\"preciseCitationSupported\":true}','[]','[]')");
        db.update("INSERT INTO source_reading_blocks(id,edition_id,unit_id,block_no,local_id,body,content_hash) VALUES(81008,81006,81007,1,'p1','合成测试',SHA2('合成测试',256))");
        db.update("UPDATE source_documents SET reviewed_reading_edition_id=81006,reviewed_parse_run_id=81005,approved_coverage='{\"unitIds\":[\"81007\"]}' WHERE id=81004");
        db.update("INSERT INTO revision_evidence(id,revision_id,document_id,location_label,quote_text,parse_run_id,reading_edition_id,locator,quote_hash) VALUES(81009,81003,81004,'fixture','合成测试',81005,81006,'{\"schemaVersion\":2,\"editionId\":\"81006\",\"ranges\":[{\"blockId\":\"81008\",\"unitId\":\"81007\",\"localId\":\"p1\",\"start\":0,\"end\":4}]}',SHA2('合成测试',256))");
    }
    Object snapshot() throws Exception {return service.getClass().getMethod("require",long.class).invoke(service,81003L);}
    @Test void acceptsPreciseReadingWithoutLegacySegmentAndRechecksRevocation() throws Exception {
        assertThat(snapshot()).isNotNull();
        @SuppressWarnings("unchecked") var batch=(Map<Long,?>)service.getClass().getMethod("eligible",Collection.class).invoke(service,List.of(81003L,999999L));
        assertThat(batch.keySet()).containsExactly(81003L);
        db.update("INSERT INTO qa_sessions(id,user_id,title) VALUES(81020,81001,'Q0')");
        db.update("INSERT INTO qa_messages(id,session_id,role,body,client_request_key) VALUES(81021,81020,'ASSISTANT','synthetic','1d782711-c684-4e6b-a267-c842a3d26a13')");
        db.update("INSERT INTO qa_runs(id,assistant_message_id,route,prompt_version,retrieval_config,status) VALUES(81022,81021,'VECTOR','q0','{}','SUCCEEDED')");
        db.update("INSERT INTO qa_retrieval_hits(id,run_id,rank_no,channel,revision_id,evidence_id,document_id,parse_run_id,reading_edition_id,locator,quote_hash,content_snapshot) SELECT 81023,81022,1,'VECTOR',revision_id,id,document_id,parse_run_id,reading_edition_id,locator,quote_hash,quote_text FROM revision_evidence WHERE id=81009");
        db.update("INSERT INTO qa_citations(message_id,citation_no,retrieval_hit_id,revision_id,evidence_id,document_id,parse_run_id,reading_edition_id,locator,quote_hash,title_snapshot,quote_snapshot) SELECT 81021,1,81023,revision_id,id,document_id,parse_run_id,reading_edition_id,locator,quote_hash,'synthetic',quote_text FROM revision_evidence WHERE id=81009");
        assertThat(db.queryForObject("SELECT segment_id FROM qa_retrieval_hits WHERE id=81023",Long.class)).isNull();
        db.update("UPDATE source_documents SET rag_use_allowed=0 WHERE id=81004");
        assertThatThrownBy(this::snapshot).hasCauseInstanceOf(IllegalStateException.class);
    }
    @Test void rejectsEveryPublicationRightsAndAnchorFailure() throws Exception {
        String[][] cases={
            {"content_resources","visibility_status='DRAFT'","visibility_status='PUBLISHED'","81002"},
            {"content_revisions","revision_state='DRAFT'","revision_state='APPROVED'","81003"},
            {"sys_users","status='DISABLED'","status='ACTIVE'","81001"},
            {"source_documents","availability='SUSPENDED'","availability='ACTIVE'","81004"},
            {"source_documents","review_state='DRAFT'","review_state='APPROVED'","81004"},
            {"source_documents","rights_status='LEGACY_UNCONFIRMED'","rights_status='DECLARED'","81004"},
            {"source_documents","quote_display_allowed=0","quote_display_allowed=1","81004"},
            {"source_documents","approved_use='REFERENCE_ONLY'","approved_use='TEXT_CITABLE'","81004"},
            {"source_documents","reviewed_reading_edition_id=NULL","reviewed_reading_edition_id=81006","81004"},
            {"source_reading_editions","capabilities='{}'","capabilities='{\"preciseCitationSupported\":true}'","81006"},
            {"source_documents","approved_coverage='{\"unitIds\":[]}'","approved_coverage='{\"unitIds\":[\"81007\"]}'","81004"},
            {"revision_evidence","quote_hash=REPEAT('0',64)","quote_hash=SHA2('合成测试',256)","81009"},
            {"revision_evidence","locator=JSON_SET(locator,'$.ranges[0].unitId','999')","locator=JSON_SET(locator,'$.ranges[0].unitId','81007')","81009"},
            {"revision_evidence","quote_text='forged'","quote_text='合成测试'","81009"}
        };
        for(var c:cases){db.update("UPDATE "+c[0]+" SET "+c[1]+" WHERE id="+c[3]);assertThatThrownBy(this::snapshot).as(c[1]).hasCauseInstanceOf(IllegalStateException.class);db.update("UPDATE "+c[0]+" SET "+c[2]+" WHERE id="+c[3]);}
        db.update("UPDATE content_resources SET published_revision_id=NULL,visibility_status='DRAFT' WHERE id=81002");
        assertThatThrownBy(this::snapshot).hasCauseInstanceOf(IllegalStateException.class);
    }
    @Test void relationRequiresRealFactEvidenceAndBothCurrentEndpoints()throws Exception {
        db.update("INSERT INTO content_resources(id,resource_type,owner_id) VALUES(81012,'KNOWLEDGE',81001)");
        db.update("INSERT INTO knowledge_entries(resource_id,knowledge_type,canonical_name) VALUES(81012,'CONCEPT','q0-target')");
        db.update("INSERT INTO content_revisions(id,resource_id,version_no,title,body,created_by,revision_state) VALUES(81013,81012,1,'target','target',81001,'APPROVED')");
        db.update("UPDATE content_resources SET published_revision_id=81013,visibility_status='PUBLISHED' WHERE id=81012");
        db.update("INSERT INTO revision_evidence(id,revision_id,document_id,location_label,quote_text,parse_run_id,reading_edition_id,locator,quote_hash) SELECT 81019,81013,document_id,location_label,quote_text,parse_run_id,reading_edition_id,locator,quote_hash FROM revision_evidence WHERE id=81009");
        var method=service.getClass().getMethod("requireRelation",long.class,long.class,long.class);
        assertThatThrownBy(()->method.invoke(service,81003L,81013L,81009L)).hasCauseInstanceOf(IllegalStateException.class);
        db.update("INSERT INTO knowledge_relations(source_resource_id,source_revision_id,target_resource_id,target_revision_id,relation_type,evidence_id) VALUES(81002,81003,81012,81013,'RELATED_TO',81009)");
        assertThat(method.invoke(service,81003L,81013L,81009L)).isNotNull();
        assertThatThrownBy(()->method.invoke(service,81003L,81013L,81019L)).hasCauseInstanceOf(IllegalStateException.class);
        db.update("UPDATE content_resources SET visibility_status='SUSPENDED' WHERE id=81012");
        assertThatThrownBy(()->method.invoke(service,81003L,81013L,81009L)).hasCauseInstanceOf(IllegalStateException.class);
    }
}
