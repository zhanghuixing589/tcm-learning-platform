package cn.tcm.platform;

import cn.tcm.platform.content.ContentSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.io.File;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import cn.tcm.platform.source.application.SourceJobs;
import cn.tcm.platform.source.infrastructure.SourceParser;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named="TCM_BOOK_BROWSER",matches="1")
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,properties={
    "tcm.jobs.enabled=false","tcm.index.jobs-enabled=false","tcm.security.allowed-origins=http://127.0.0.1:19460"})
class BookImportBrowserTest {
    @Autowired ContentSupport c;
    @Autowired PasswordEncoder passwords;
    @LocalServerPort int port;

    private long account(String name,String hash,String role) {
        long user=c.insert("INSERT INTO sys_users(username,password_hash,nickname) VALUES(?,?,?)",name,hash,name);
        c.db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code IN ('LEARNER',?)",user,role);
        return user;
    }

    @Autowired SourceJobs jobs;
    @Autowired SourceParser parser;
    private static final String internal=UUID.randomUUID().toString();
    private static final int processingPort=availablePort();
    private static int availablePort(){
        try(var socket=new java.net.ServerSocket(0,1,java.net.InetAddress.getByName("127.0.0.1"))){
            return socket.getLocalPort();
        }catch(java.io.IOException e){throw new IllegalStateException(e);}
    }
    private static final String realDir=System.getenv("TCM_K5_REAL_DIR");
    private static final String endpoint=System.getenv("TCM_K5_ENDPOINT");
    private static final String storageSecret=System.getenv("TCM_K5_SECRET");
    @DynamicPropertySource static void processor(DynamicPropertyRegistry props){
        if(realDir!=null){
            if(endpoint==null || !endpoint.matches("http://127[.]0[.]0[.]1:[0-9]{4,5}") || storageSecret==null)
                throw new IllegalStateException("Real books require an isolated object store");
            props.add("tcm.storage.minio.endpoint",()->endpoint);
            props.add("tcm.storage.minio.bucket",()->"k5-acceptance");
            props.add("tcm.storage.minio.access-key",()->"k5-local");
            props.add("tcm.storage.minio.secret-key",()->storageSecret);
        }
        props.add("tcm.ai.base-url",()->"http://127.0.0.1:"+processingPort);
        props.add("tcm.ai.internal-token",()->internal);
    }

    private void verifyBooks(long author,long reviewer) throws Exception {
        assertThat(c.count("SELECT COUNT(*) FROM source_documents WHERE submitted_by=?",author)).isEqualTo(4);
        assertThat(c.count("SELECT COUNT(*) FROM science_resources WHERE submitted_by=?",author)).isZero();
        var rows=c.db.queryForList("""
            SELECT d.title,f.sha256,
               (SELECT COUNT(*) FROM source_reading_units u WHERE u.edition_id=d.active_reading_edition_id) AS units,
               (SELECT COUNT(*) FROM source_reading_blocks b WHERE b.edition_id=d.active_reading_edition_id) AS blocks
            FROM source_documents d JOIN file_objects f ON f.id=d.file_id
            JOIN review_tasks t ON t.document_id=d.id
            WHERE d.submitted_by=? AND t.reviewer_id=? AND t.status='APPROVED'
              AND d.review_state='APPROVED' AND d.source_type='BOOK' AND d.availability='ACTIVE'
              AND d.reviewed_reading_edition_id=d.active_reading_edition_id AND d.approved_use='REFERENCE_ONLY'
              AND d.public_reading_allowed=0 AND d.public_download_allowed=0 AND d.quote_display_allowed=0 AND d.rag_use_allowed=0
            """,author,reviewer);
        assertThat(rows.size()).isEqualTo(4);
        var files=new java.util.HashMap<String,Path>();
        try(var paths=Files.walk(Path.of(realDir))){
            paths.filter(Files::isRegularFile).filter(v->v.toString().endsWith(".epub"))
                .forEach(v->files.put(v.getFileName().toString(),v));
        }
        for(var row:rows){
            String title=row.get("title").toString();
            var path=files.remove(title+".epub");
            assertThat(path!=null).isTrue();
            byte[] hash=java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path));
            assertThat(java.util.HexFormat.of().formatHex(hash).equalsIgnoreCase(row.get("sha256").toString())).isTrue();
            assertThat(((Number)row.get("units")).intValue()).isPositive();
            assertThat(((Number)row.get("blocks")).intValue()).isPositive();
            System.out.println("K5_VERIFIED "+java.util.HexFormat.of().formatHex(hash,0,5)+" units="+row.get("units")+" blocks="+row.get("blocks"));
        }
        assertThat(files.size()).isZero();
    }

    private void book(Path file) throws Exception {
        try(var zip=new ZipOutputStream(Files.newOutputStream(file))){
            entry(zip,"mimetype","application/epub+zip");
            entry(zip,"META-INF/container.xml","<container xmlns='urn:oasis:names:tc:opendocument:xmlns:container'><rootfiles><rootfile full-path='OPS/book.opf' media-type='application/oebps-package+xml'/></rootfiles></container>");
            entry(zip,"OPS/book.opf","""
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="book">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>K5样本甲</dc:title>
                <dc:creator>样本编者</dc:creator><dc:identifier id="book">K5</dc:identifier><dc:language>zh</dc:language></metadata>
                <manifest><item id="unit" href="unit.xhtml" media-type="application/xhtml+xml"/></manifest>
                <spine><itemref idref="unit"/></spine></package>
                """);
            entry(zip,"OPS/unit.xhtml","<html xmlns='http://www.w3.org/1999/xhtml'><head><title>卷一</title></head><body><h1>卷一</h1><p>古籍导入合成样本正文，仅用于联调验证。</p></body></html>");
        }
    }
    private void entry(ZipOutputStream zip,String name,String contents) throws Exception {
        var e=new ZipEntry(name);
        e.setTime(1600000000000L);
        zip.putNextEntry(e);
        zip.write(contents.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    @Test void importAndReview(@org.junit.jupiter.api.io.TempDir Path temp) throws Exception {
        assertThat(c.db.queryForObject("SELECT DATABASE()",String.class))
            .matches("qa_q0_[a-f0-9]{32}").isEqualTo(System.getenv("TCM_QA_TEST_SCHEMA"));
        String prefix="k5_"+UUID.randomUUID().toString().substring(0,10);
        String secret="K5!a"+UUID.randomUUID();
        String hash=passwords.encode(secret);
        long author=account(prefix+"a",hash,"CONTRIBUTOR");
        long reviewer=account(prefix+"r",hash,"PROFESSIONAL_REVIEWER");
        long verifier=account(prefix+"s","unused","ADMIN");
        if(realDir!=null) account(prefix+"v",hash,"LEARNER");
        long domain=c.insert("INSERT INTO professional_domains(code,name,keywords) VALUES(?,?,JSON_ARRAY('K5样本'))",prefix,"古籍验收领域");
        c.db.update("""
            INSERT INTO professional_authorizations(user_id,domain_id,operation,starts_at,expires_at,status,evidence,verified_by)
            VALUES(?,?,'SOURCE_ADMISSION',UTC_TIMESTAMP(3)-INTERVAL 1 DAY,UTC_TIMESTAMP(3)+INTERVAL 1 DAY,'ACTIVE','K5 fixture',?)
            """,reviewer,domain,verifier);
        Path epub=temp.resolve("fixture.epub");
        if(realDir==null) book(epub);
        else {
            var minio=io.minio.MinioClient.builder().endpoint(endpoint).credentials("k5-local",storageSecret).build();
            minio.makeBucket(io.minio.MakeBucketArgs.builder().bucket("k5-acceptance").build());
            c.db.update("""
                INSERT INTO professional_authorizations(user_id,domain_id,operation,starts_at,expires_at,status,evidence,verified_by)
                SELECT ?,id,'SOURCE_ADMISSION',UTC_TIMESTAMP(3)-INTERVAL 1 DAY,UTC_TIMESTAMP(3)+INTERVAL 1 DAY,
                    'ACTIVE','K5 isolated workflow verification',? FROM professional_domains WHERE active=1 AND id<>?
                """,reviewer,verifier,domain);
        }
        var py=new ProcessBuilder(new File("../ai-service/.venv/Scripts/python.exe").getAbsolutePath(),"-m","uvicorn","app.main:create_app","--factory",
                "--host","127.0.0.1","--port",""+processingPort,"--no-access-log")
            .directory(new File("../ai-service")).redirectErrorStream(true).redirectOutput(new File("../runtime/k5-parser.log"));

        py.environment().keySet().removeIf(k->k.startsWith("AI_"));
        py.environment().remove("TCM_K5_SECRET");
        py.environment().put("AI_INTERNAL_TOKEN",internal);
        py.environment().put("BACKEND_URL","http://127.0.0.1:"+port);
        var service=py.start();
        try {
            for(int i=0;i<150 && service.isAlive();i++){
                if(Files.readString(Path.of("../runtime/k5-parser.log")).contains("Uvicorn running"))break;
                Thread.sleep(200);
            }
            assertThat(service.isAlive()).isTrue();
            var pb=new ProcessBuilder("node","../frontend/e2e/book-import-live.cjs",""+port,prefix,epub.toString())
                .redirectErrorStream(true).redirectOutput(new File("../runtime/k5-live-step.log"));
            pb.environment().remove("TCM_K5_SECRET");
            pb.environment().put("K5_PASSWORD",secret);
            var browser=pb.start();
            try{
                long deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(realDir==null?4:12);
                while(!browser.waitFor(500,TimeUnit.MILLISECONDS) && System.nanoTime()<deadline){
                    var lease=jobs.claim();
                    if(lease!=null) assertThat(jobs.completeDocument(lease,parser.process(lease),null)).isTrue();
                }
                assertThat(browser.waitFor(5,TimeUnit.SECONDS)).isTrue();
                assertThat(browser.exitValue()).as("see runtime/k5-live-step.log").isZero();
            } finally {if(browser.isAlive())browser.destroyForcibly();}
        } finally {service.destroy();if(!service.waitFor(5,TimeUnit.SECONDS))service.destroyForcibly();}
        if(realDir!=null){
            verifyBooks(author,reviewer);
            return;
        }
        assertThat(c.count("SELECT COUNT(*) FROM source_documents WHERE submitted_by=? AND source_type='BOOK'",author)).isEqualTo(2);
        assertThat(c.count("""
            SELECT COUNT(*) FROM source_documents d JOIN science_resources r ON r.origin_source_id=d.id
            JOIN science_revisions v ON v.id=r.current_revision_id
            WHERE d.submitted_by=? AND d.review_state='APPROVED' AND d.file_id=v.file_id AND r.catalog_kind='BOOK'
            AND v.review_state='DRAFT' AND r.published_revision_id IS NULL
            """,author)).isOne();
    }
}
