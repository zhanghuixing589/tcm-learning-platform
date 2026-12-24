package cn.tcm.platform;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

/** Real MySQL upgrade checks. Every test owns a fresh schema on the worktree's isolated instance. */
class ScienceMigrationTest {
    private String schema;
    private String serverUrl;
    private String url;
    private Connection admin;
    private Connection db;

    @BeforeEach void isolatedSchema() throws Exception {
        Path runtime=Path.of("..", "runtime").toAbsolutePath().normalize().toRealPath();
        JsonNode state=new ObjectMapper().readTree(runtime.resolve("dev-mysql.json").toFile());
        Path scratch=Path.of(state.path("scratch").asText()).toAbsolutePath().normalize().toRealPath();
        assertThat(scratch.startsWith(runtime)).as("MySQL data directory must belong to this worktree").isTrue();
        int port=state.path("port").asInt();
        assertThat(port).isBetween(1024,65535);
        serverUrl="jdbc:mysql://127.0.0.1:"+port+"/";
        String options="?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&characterEncoding=UTF-8";
        admin=DriverManager.getConnection(serverUrl+options,"root","");
        schema="science_migration_"+UUID.randomUUID().toString().replace("-", "");
        admin.createStatement().execute("CREATE DATABASE `"+schema+"` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
        url=serverUrl+schema+options;
        db=DriverManager.getConnection(url,"root","");
    }
    @AfterEach void dropOnlyOwnedSchema() throws Exception {
        if(db!=null) db.close();
        if(admin!=null) {
            try {
                if(schema!=null && schema.matches("science_migration_[a-f0-9]{32}"))
                    admin.createStatement().execute("DROP DATABASE `"+schema+"`");
            } finally { admin.close(); }
        }
    }
    private void migrate(String target) {
        var config=Flyway.configure().dataSource(url,"root","").locations("classpath:db/migration").cleanDisabled(true);
        if(target!=null) config.target(target);
        config.load().migrate();
    }
    private void sql(String query) throws SQLException { try(var st=db.createStatement()){st.execute(query);} }
    private long number(String query) throws SQLException {try(var st=db.createStatement();var rs=st.executeQuery(query)){rs.next();return rs.getLong(1);}}
    private String string(String query) throws SQLException {try(var st=db.createStatement();var rs=st.executeQuery(query)){rs.next();return rs.getString(1);}}

    @Test void v21ScienceUpgradePreservesObjectsAndSeparatesTaskCaseTargets()throws Exception{
        migrate("21");
        sql("INSERT INTO sys_users(id,username,password_hash,nickname) VALUES(900001,'science_p4','unused','Migration fixture')");
        sql("INSERT INTO file_objects(id,sha256,storage_key,original_name,mime_type,byte_size,uploaded_by) VALUES(900001,REPEAT('a',64),'fixture','fixture.txt','text/plain',10,900001)");
        sql("INSERT INTO source_documents(id,file_id,title,source_type,submitted_by) VALUES(900001,900001,'Source','BOOK',900001)");
        sql("INSERT INTO review_tasks(id,document_id,submitted_by) VALUES(900001,900001,900001)");
        sql("INSERT INTO science_resources(id,submitted_by) VALUES(900001,900001),(900002,900001)");
        sql("INSERT INTO science_revisions(id,resource_id,version_no,file_id,title,rights,submitted_by) VALUES(900001,900001,1,900001,'Science one','{}',900001),(900002,900002,1,900001,'Science two','{}',900001)");
        sql("UPDATE science_resources SET current_revision_id=id WHERE id IN (900001,900002)");
        String original=string("SELECT SHA2(CONCAT(id,':',file_id,':',title,':',review_state,':',availability),256) FROM source_documents WHERE id=900001");
        migrate(null);
        assertThat(number("SELECT COUNT(*) FROM science_publication_events")).isZero();
        assertThat(number("SELECT COUNT(*) FROM science_resources WHERE publication_state='DRAFT'")).isEqualTo(2);
        assertThat(number("SELECT document_id FROM review_tasks WHERE id=900001")).isEqualTo(900001);
        assertThat(string("SELECT SHA2(CONCAT(id,':',file_id,':',title,':',review_state,':',availability),256) FROM source_documents WHERE id=900001")).isEqualTo(original);
        sql("INSERT INTO review_tasks(id,science_revision_id,science_review_type,submitted_by,science_round) VALUES(900002,900001,'PROFESSIONAL',900001,0)");
        sql("INSERT INTO review_tasks(id,science_revision_id,science_review_type,submitted_by,science_round) VALUES(900003,900002,'PROFESSIONAL',900001,0)");
        sql("INSERT INTO science_cases(id,resource_id,revision_id,case_type,category,original_task_id,requested_by,reason,evidence,evidence_hash,required_domain_ids) VALUES(900001,900002,900002,'DISPUTE','MEDICAL',900003,900001,'fixture','[]',REPEAT('b',64),'[]')");
        sql("INSERT INTO professional_domains(id,code,name,keywords,active) VALUES(900001,'science-p4-domain','Science migration domain','[]',1)");
        assertThatThrownBy(()->sql("UPDATE review_tasks SET science_case_id=900001 WHERE id=900002")).isInstanceOf(SQLException.class);
        assertThatThrownBy(()->sql("INSERT INTO review_tasks(document_id,science_revision_id,science_review_type,submitted_by) VALUES(900001,900001,'OPERATIONS',900001)")).isInstanceOf(SQLException.class);
        assertThatThrownBy(()->sql("INSERT INTO science_professional_opinions(revision_id,review_task_id,domain_id,reviewer_id,outcome,note,evidence,basis_hash,rule_version) VALUES(900002,900002,900001,900001,'APPROVED','fixture','[]',REPEAT('c',64),'fixture')")).isInstanceOf(SQLException.class);
        assertThatThrownBy(()->sql("UPDATE science_cases SET review_task_floor=900002 WHERE id=900001")).isInstanceOf(SQLException.class);
        migrate(null);assertThat(number("SELECT COUNT(*) FROM flyway_schema_history WHERE success=1")).isEqualTo(49);
    }
    @Test void v17UpgradeRetainsFrozenEvidenceIdsDigestAndCompositeForeignKeys()throws Exception{
        migrate("17");
        sql("INSERT INTO sys_users(id,username,password_hash,nickname) VALUES(900001,'science_legacy','unused','Migration fixture')");
        sql("INSERT INTO file_objects(id,sha256,storage_key,original_name,mime_type,byte_size,uploaded_by) VALUES(900001,REPEAT('a',64),'fixture','fixture.txt','text/plain',10,900001)");
        sql("INSERT INTO source_documents(id,file_id,title,source_type,submitted_by) VALUES(900001,900001,'Original','BOOK',900001)");
        sql("INSERT INTO document_parse_runs(id,document_id,parse_version,parser_name,status) VALUES(900001,900001,1,'deterministic-v2','SUCCEEDED')");
        sql("INSERT INTO document_segments(id,document_id,parse_run_id,segment_no,body,content_hash) VALUES(900001,900001,900001,1,'frozen',SHA2('frozen',256))");
        sql("INSERT INTO source_reading_editions(id,document_id,parse_run_id,processing_run_id,reading_version_no,schema_version,parser_name,format,file_sha256,capabilities,reading_modes,stage_results,metadata,outline,warnings) VALUES(900001,900001,900001,900001,1,2,'deterministic-v2','TXT',REPEAT('a',64),'{}','[\"PLAIN_TEXT\"]','{}','{}','[]','[]')");
        sql("INSERT INTO source_reading_units(id,edition_id,unit_no,unit_type,title,nodes,capabilities,reading_modes,warnings) VALUES(900001,900001,1,'TEXT_SECTION','Frozen','[]','{}','[]','[]')");
        sql("INSERT INTO source_reading_blocks(id,edition_id,unit_id,block_no,local_id,body,content_hash) VALUES(900001,900001,900001,1,'b1','frozen',SHA2('frozen',256))");
        sql("INSERT INTO source_reading_excerpts(id,user_id,document_id,edition_id,parse_run_id,locator,location_label,quote_text,quote_hash,selection_hash) VALUES(900001,900001,900001,900001,900001,'{\"schemaVersion\":2,\"editionId\":\"900001\",\"ranges\":[{\"blockId\":\"900001\",\"start\":0,\"end\":6}]}','Frozen','frozen',SHA2('frozen',256),REPEAT('b',64))");
        sql("INSERT INTO content_resources(id,resource_type,owner_id) VALUES(900001,'KNOWLEDGE',900001)");
        sql("INSERT INTO content_revisions(id,resource_id,version_no,title,body,created_by) VALUES(900001,900001,1,'Frozen knowledge','frozen',900001)");
        sql("INSERT INTO revision_evidence(id,revision_id,document_id,segment_id,location_label,quote_text,parse_run_id,reading_edition_id,locator,quote_hash) SELECT 900001,900001,document_id,900001,location_label,quote_text,parse_run_id,edition_id,locator,quote_hash FROM source_reading_excerpts WHERE id=900001");
        sql("SET SESSION group_concat_max_len=16000");String digest=digest();String keys=foreignKeys();
        for(String target:java.util.List.of("18","19","20","21")){migrate(target);assertThat(digest()).isEqualTo(digest);assertThat(foreignKeys()).isEqualTo(keys);}
        assertThat(number("SELECT COUNT(*) FROM science_resources")).isZero();assertThat(number("SELECT COUNT(*) FROM file_processing_products")).isZero();
        assertThatThrownBy(()->sql("UPDATE source_reading_editions SET document_id=NULL WHERE id=900001")).isInstanceOf(SQLException.class);
        migrate(null);assertThat(digest()).isEqualTo(digest);
    }
    private String digest()throws Exception{return string("SELECT SHA2(CONCAT(d.id,':',d.file_id,':',p.id,':',s.id,':',s.content_hash,':',e.id,':',b.id,':',b.content_hash,':',x.id,':',x.locator,':',x.quote_hash,':',k.id,':',k.locator,':',k.quote_hash),256) FROM source_documents d JOIN document_parse_runs p ON p.document_id=d.id JOIN document_segments s ON s.parse_run_id=p.id JOIN source_reading_editions e ON e.document_id=d.id JOIN source_reading_blocks b ON b.edition_id=e.id JOIN source_reading_excerpts x ON x.edition_id=e.id JOIN revision_evidence k ON k.reading_edition_id=e.id WHERE d.id=900001");}
    private String foreignKeys()throws Exception{return string("SELECT GROUP_CONCAT(CONCAT(CONSTRAINT_NAME,':',COLUMN_NAME,':',REFERENCED_TABLE_NAME,':',REFERENCED_COLUMN_NAME) ORDER BY CONSTRAINT_NAME,ORDINAL_POSITION SEPARATOR '|') FROM information_schema.KEY_COLUMN_USAGE WHERE TABLE_SCHEMA=DATABASE() AND REFERENCED_TABLE_NAME IS NOT NULL AND TABLE_NAME IN ('document_segments','revision_evidence','source_reading_excerpts','source_reading_units','source_reading_blocks')");}
    @Test void emptySchemaHasIndependentStatesAndRejectsMismatchedProcessingFile()throws Exception{
        migrate(null);assertThat(number("SELECT COUNT(*) FROM science_resources")).isZero();
        assertThat(number("SELECT COUNT(*) FROM information_schema.TABLE_CONSTRAINTS WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='science_revision_processing' AND CONSTRAINT_TYPE='FOREIGN KEY'")).isEqualTo(2);
        assertThat(number("SELECT COUNT(*) FROM information_schema.TABLE_CONSTRAINTS WHERE TABLE_SCHEMA=DATABASE() AND CONSTRAINT_NAME IN ('fk_reading_edition_run','fk_reading_processing_run','fk_science_current','fk_science_published','ck_job_science_target','ck_edition_business_target')")).isEqualTo(6);
        sql("INSERT INTO sys_users(id,username,password_hash,nickname) VALUES(900001,'science_new','unused','Fixture')");
        sql("INSERT INTO file_objects(id,sha256,storage_key,original_name,mime_type,byte_size,uploaded_by) VALUES(900001,REPEAT('a',64),'a','a.txt','text/plain',10,900001),(900002,REPEAT('b',64),'b','b.txt','text/plain',10,900001)");
        sql("INSERT INTO science_resources(id,submitted_by) VALUES(900001,900001)");
        sql("INSERT INTO science_revisions(id,resource_id,version_no,file_id,title,rights,submitted_by) VALUES(900001,900001,1,900002,'Science','{}',900001)");
        sql("INSERT INTO file_processing_products(id,file_id,file_sha256,processor_version) VALUES(900001,900001,REPEAT('a',64),'deterministic-v2/schema-2/isolated-v2')");
        assertThatThrownBy(()->sql("INSERT INTO science_revision_processing(revision_id,file_id,product_id) VALUES(900001,900002,900001)")).isInstanceOf(SQLException.class);
        assertThatThrownBy(()->sql("UPDATE science_resources SET publication_state='PUBLISHED' WHERE id=900001")).isInstanceOf(SQLException.class);
    }
}

