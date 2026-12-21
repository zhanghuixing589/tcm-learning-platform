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
class RagFoundationMigrationTest {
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
        schema="qa_migration_"+UUID.randomUUID().toString().replace("-", "");
        admin.createStatement().execute("CREATE DATABASE `"+schema+"` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
        url=serverUrl+schema+options;
        db=DriverManager.getConnection(url,"root","");
    }
    @AfterEach void dropOnlyOwnedSchema() throws Exception {
        if(db!=null) db.close();
        if(admin!=null) {
            try {
                if(schema!=null && schema.matches("qa_migration_[a-f0-9]{32}"))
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
    private boolean columnExists(String table,String column) throws SQLException {
        return number("SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='"+table+"' AND column_name='"+column+"'")==1;
    }

    @Test void upgradesV33WithoutChangingOldRowsAndEnforcesNewConstraints() throws Exception {
        assertThat(java.nio.file.Files.exists(Path.of("src/main/resources/db/migration/V34__rag_foundation.sql"))).as("Q0 migration is not implemented").isTrue();
        migrate("33");
        sql("INSERT INTO sys_users(id,username,password_hash,nickname) VALUES(91001,'qa_old','unused','old')");
        sql("INSERT INTO content_resources(id,resource_type,owner_id) VALUES(91002,'KNOWLEDGE',91001)");
        sql("INSERT INTO content_revisions(id,resource_id,version_no,title,body,created_by) VALUES(91003,91002,1,'old','old',91001)");
        sql("INSERT INTO qa_sessions(id,user_id,title) VALUES(91004,91001,'old')");
        sql("INSERT INTO qa_messages(id,session_id,role,body,client_request_key) VALUES(91005,91004,'ASSISTANT','old answer','1d782711-c684-4e6b-a267-c842a3d26a13')");
        sql("INSERT INTO qa_runs(id,assistant_message_id,route,prompt_version,retrieval_config,status) VALUES(91006,91005,'VECTOR','old','{}','SUCCEEDED')");
        sql("INSERT INTO qa_retrieval_hits(id,run_id,rank_no,channel,revision_id,content_snapshot) VALUES(91007,91006,1,'VECTOR',91003,'old quote')");
        sql("INSERT INTO qa_citations(id,message_id,citation_no,retrieval_hit_id,revision_id,title_snapshot,quote_snapshot) VALUES(91008,91005,1,91007,91003,'old','old quote')");
        var oldColumns=oldColumns();
        var oldFingerprints=fingerprints(oldColumns);
        String oldAnswer=rows("SELECT * FROM qa_messages");
        String before=rows("SELECT id,code,name FROM sys_roles ORDER BY id");
        // Verify the original full-table snapshot before V38 adds permission catalog rows.
        migrate("37");
        assertThat(fingerprints(oldColumns)).as("all V33 tables, original column definitions and original rows").isEqualTo(oldFingerprints);
        migrate(null);
        assertThat(rows("SELECT id,code,name FROM sys_roles ORDER BY id")).isEqualTo(before);
        assertThat(rows("SELECT * FROM qa_messages")).isEqualTo(oldAnswer);
        assertThat(rows("SELECT reading_edition_id,locator,quote_hash FROM qa_citations WHERE id=91008")).isEqualTo("null|null|null|\n");
        assertThat(rows("SELECT id,active_generation_id,lock_version FROM rag_index_head")).isEqualTo("1|null|0|\n");
        assertThat(rows("SELECT COUNT(*) FROM rag_index_generations")).isEqualTo("0|\n");
        sql("INSERT INTO rag_index_generations(generation,config_hash,config,status) VALUES('g1',REPEAT('a',64),'{}','BUILDING')");
        assertThatThrownBy(()->sql("INSERT INTO rag_index_generations(generation,config_hash,config,status) VALUES('g2',REPEAT('b',64),'{}','INVALID')")).isInstanceOf(SQLException.class);
        assertThatThrownBy(()->sql("INSERT INTO rag_index_head(id) VALUES(2)")).isInstanceOf(SQLException.class);
        sql("INSERT INTO async_jobs(id,job_type,idempotency_key,revision_id) VALUES(91009,'VECTOR_INDEX','q0-test',91003)");
        sql("INSERT INTO async_job_attempts(id,job_id,attempt_no,run_token,started_at,status) VALUES(91010,91009,1,'1d782711-c684-4e6b-a267-c842a3d26a13',UTC_TIMESTAMP(3),'RUNNING')");
        sql("INSERT INTO rag_index_artifacts(generation_id,job_id,attempt_id,revision_id,channel,content_hash,expected_count,storage_key) VALUES(1,91009,91010,91003,'VECTOR',REPEAT('a',64),1,'owned-artifact')");
        assertThatThrownBy(()->sql("INSERT INTO rag_index_artifacts(generation_id,job_id,attempt_id,revision_id,channel,content_hash,expected_count,storage_key) VALUES(1,91009,91010,91003,'VECTOR',REPEAT('a',64),1,'duplicate-attempt')")).isInstanceOf(SQLException.class);
        assertThatThrownBy(()->sql("UPDATE rag_index_artifacts SET actual_count=-1")).isInstanceOf(SQLException.class);
        assertThatThrownBy(()->sql("INSERT INTO rag_index_artifacts(generation_id,job_id,attempt_id,revision_id,channel,status,content_hash,expected_count,storage_key) VALUES(999,999,999,999,'VECTOR','STAGING',REPEAT('a',64),1,'x')")).isInstanceOf(SQLException.class);
        assertThat(rows("SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name IN ('qa_retrieval_hits','qa_citations') AND column_name='reading_edition_id'")).isEqualTo("2|\n");
        // Separate clean installation exercises all migrations including V34.
        sql("CREATE DATABASE `"+schema+"_empty` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
        try { Flyway.configure().dataSource(serverUrl+schema+"_empty?connectionTimeZone=UTC","root","").load().migrate(); }
        finally {sql("DROP DATABASE `"+schema+"_empty`");}
    }
    private String rows(String query)throws SQLException {var b=new StringBuilder();try(var st=db.createStatement();var r=st.executeQuery(query)){while(r.next()){for(int i=1;i<=r.getMetaData().getColumnCount();i++)b.append(r.getString(i)).append('|');b.append('\n');}}return b.toString();}
    private java.util.Map<String,java.util.List<String>> oldColumns()throws SQLException {
        var result=new java.util.TreeMap<String,java.util.List<String>>();
        try(var st=db.createStatement();var tables=st.executeQuery("SELECT table_name FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name<>'flyway_schema_history' AND table_type='BASE TABLE' ORDER BY table_name")){
            while(tables.next()){
                String table=tables.getString(1);var columns=new java.util.ArrayList<String>();
                try(var query=db.prepareStatement("SELECT column_name FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name=? ORDER BY ordinal_position")){
                    query.setString(1,table);try(var names=query.executeQuery()){while(names.next())columns.add(names.getString(1));}
                }
                result.put(table,java.util.List.copyOf(columns));
            }
        }
        return result;
    }
    private java.util.Map<String,String> fingerprints(java.util.Map<String,java.util.List<String>> original)throws Exception {
        var result=new java.util.TreeMap<String,String>();
        for(var entry:original.entrySet()){
            String table=entry.getKey();if(!table.matches("[A-Za-z0-9_]+"))throw new IllegalStateException("Unsafe test identifier");
            var content=new StringBuilder();
            try(var q=db.prepareStatement("SELECT column_name,column_type,is_nullable,column_default,extra FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name=? ORDER BY ordinal_position")){
                q.setString(1,table);try(var r=q.executeQuery()){while(r.next())if(entry.getValue().contains(r.getString(1)))content.append(encodedRow(r));}
            }
            for(String column:entry.getValue())if(!column.matches("[A-Za-z0-9_]+"))throw new IllegalStateException("Unsafe test column");
            var selected=entry.getValue().stream().map(x->"`"+x+"`").collect(java.util.stream.Collectors.joining(","));
            var data=new java.util.ArrayList<String>();try(var st=db.createStatement();var r=st.executeQuery("SELECT "+selected+" FROM `"+table+"`")){while(r.next())data.add(encodedRow(r));}
            java.util.Collections.sort(data);data.forEach(content::append);
            var digest=java.security.MessageDigest.getInstance("SHA-256").digest(content.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            result.put(table,java.util.HexFormat.of().formatHex(digest));
        }
        return result;
    }
    private String encodedRow(java.sql.ResultSet row)throws SQLException {
        var value=new StringBuilder();for(int i=1;i<=row.getMetaData().getColumnCount();i++){String cell=row.getString(i);value.append(cell==null?"N;":"S"+cell.length()+":"+cell+";");}return value.append('\n').toString();
    }
}
