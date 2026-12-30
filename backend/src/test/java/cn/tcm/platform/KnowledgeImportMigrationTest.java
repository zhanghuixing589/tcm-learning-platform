package cn.tcm.platform;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;

class KnowledgeImportMigrationTest {
    @Test void upgradePreservesPendingAndConvertedRows() throws Exception {
        var runtime=Path.of("..","runtime").toRealPath();
        var state=new ObjectMapper().readTree(runtime.resolve("dev-mysql.json").toFile());
        assertThat(Path.of(state.path("scratch").asText()).toRealPath().startsWith(runtime)).isTrue();
        int port=state.path("port").asInt();
        assertThat(port).isBetween(1024,65535);
        String schema="k2_migration_"+UUID.randomUUID().toString().replace("-","");
        String base="jdbc:mysql://127.0.0.1:"+port+"/";
        String url=base+schema+"?characterEncoding=UTF-8";
        try(var admin=DriverManager.getConnection(base,"root","");var ddl=admin.createStatement()){
            ddl.execute("CREATE DATABASE `"+schema+"` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
            try(var db=DriverManager.getConnection(url,"root","");var st=db.createStatement()){
                Flyway.configure().dataSource(url,"root","").target("51").load().migrate();
                st.execute("INSERT INTO sys_users(id,username,password_hash,nickname) VALUES(911,'test_import','fixture','fixture')");
                st.execute("INSERT INTO content_resources(id,resource_type,owner_id) VALUES(912,'KNOWLEDGE',911)");
                st.execute("INSERT INTO knowledge_entries(resource_id,knowledge_type,canonical_name) VALUES(912,'FORMULA',NULL)");
                st.execute("INSERT INTO knowledge_import_batches(id,owner_id,fingerprint,filename,headers,field_mapping,row_count) VALUES(1,911,REPEAT('a',64),'test.csv',JSON_ARRAY('name','body'),JSON_OBJECT('type','FORMULA','fields',JSON_ARRAY('name','body')),2)");
                st.execute("""
                    INSERT INTO knowledge_import_rows(batch_id,row_no,raw_cells,kind,entry_name,issue,draft_id)
                    VALUES(1,1,JSON_ARRAY('甲','原文'),'HERB','甲','READY',NULL),
                          (1,2,JSON_ARRAY('乙','正文'),'FORMULA','乙','DRAFT',912)
                    """);
                Flyway.configure().dataSource(url,"root","").load().migrate();
                try(var rs=st.executeQuery("""
                    SELECT COUNT(*) FROM knowledge_import_rows
                    WHERE lock_version=0 AND skipped=0 AND herb_revision_id IS NULL AND
                    ((issue='READY' AND JSON_UNQUOTE(JSON_EXTRACT(raw_cells,'$[1]'))='原文') OR
                     (issue='DRAFT' AND draft_id=912))
                    """)){
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getInt(1)).isEqualTo(2);
                }
                assertThatThrownBy(()->st.execute("UPDATE knowledge_import_rows SET skipped=1 WHERE draft_id=912"))
                    .isInstanceOf(java.sql.SQLException.class);
            }finally{
                if(schema.matches("k2_migration_[a-f0-9]{32}"))ddl.execute("DROP DATABASE `"+schema+"`");
            }
        }
    }
}
