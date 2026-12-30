package cn.tcm.platform;

import cn.tcm.platform.source.application.SourceJobs;
import cn.tcm.platform.source.domain.SourceProcessing;
import cn.tcm.platform.source.infrastructure.SourceParser;

import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties={"tcm.jobs.enabled=false","tcm.ai.internal-token=science-process-test"})
@AutoConfigureMockMvc @Transactional
class ScienceResourceIntegrationTest {
    @Test void selectingOneJobCannotClaimOrPostponeAnotherQueuedJob()throws Exception{
        var u=user("CONTRIBUTOR");var a=create(u,upload(u,"First isolated job "+UUID.randomUUID()));var b=create(u,upload(u,"Second isolated job "+UUID.randomUUID()));
        long first=post(u,"/api/v1/science/resources/"+a.path("id").asText()+"/process",Map.of(),200).path("jobId").asLong();
        long second=post(u,"/api/v1/science/resources/"+b.path("id").asText()+"/process",Map.of(),200).path("jobId").asLong();
        var before=db.queryForMap("SELECT status,available_at,attempt_count FROM async_jobs WHERE id=?",first);
        assertThat(jobs.claim(second).id()).isEqualTo(second);assertThat(jobs.claim(Long.MAX_VALUE)).isNull();
        assertThat(db.queryForMap("SELECT status,available_at,attempt_count FROM async_jobs WHERE id=?",first)).isEqualTo(before);
    }
    @Test void approvedOwnedBookCanStartIndependentScienceDraft() throws Exception {
        var author=user("CONTRIBUTOR");
        var other=user("CONTRIBUTOR");
        var reader=user("LEARNER");
        String body="K5 "+UUID.randomUUID();
        String file=upload(author,body);
        assertThat(upload(other,body)).isEqualTo(file);
        String replacement=upload(author,"different "+body);
        db.update("""
            INSERT INTO source_documents(title,source_type,file_id,submitted_by,review_state)
            VALUES('合成古籍','BOOK',?,?,'DRAFT')
            """,file,author.id());
        var origin=db.queryForMap("SELECT id,lock_version FROM source_documents WHERE file_id=? AND submitted_by=?",file,author.id());
        String url="/api/v1/science/resources/from-source/"+origin.get("id");
        var payload=new java.util.HashMap<String,Object>();
        payload.put("expectedVersion",origin.get("lock_version"));
        payload.put("requestKey",UUID.randomUUID().toString());
        payload.put("draft",input(file));
        post(reader,url,payload,403);
        post(other,url,payload,404);
        post(author,url,payload,409);
        db.update("UPDATE source_documents SET review_state='APPROVED',source_type='WEB' WHERE id=?",origin.get("id"));
        post(author,url,payload,409);
        db.update("UPDATE source_documents SET source_type='BOOK' WHERE id=?",origin.get("id"));
        payload.put("expectedVersion",-1);
        post(author,url,payload,409);
        payload.put("expectedVersion",origin.get("lock_version"));
        payload.put("draft",input(replacement));
        post(author,url,payload,400);
        payload.put("draft",input(file));
        db.update("UPDATE source_documents SET file_id=? WHERE id=?",replacement,origin.get("id"));
        db.update("UPDATE source_documents SET submitted_by=? WHERE id=?",other.id(),origin.get("id"));
        payload.put("draft",input(replacement));
        post(other,url,payload,404);
        db.update("UPDATE source_documents SET submitted_by=?,file_id=? WHERE id=?",author.id(),file,origin.get("id"));
        payload.put("draft",input(file));
        var draft=post(author,url,payload,200);
        assertThat(draft.path("originSourceId").asText()).isEqualTo(origin.get("id").toString());
        assertThat(draft.path("catalogKind").asText()).isEqualTo("BOOK");
        assertThat(draft.path("fileId").asText()).isEqualTo(file);
        assertThat(draft.path("reviewState").asText()).isEqualTo("DRAFT");
        assertThat(draft.path("publicationState").asText()).isNotEqualTo("PUBLISHED");
        post(author,url,payload,409);
        db.update("UPDATE source_documents SET availability='SUSPENDED' WHERE id=?",origin.get("id"));
        payload.put("requestKey",UUID.randomUUID().toString());
        post(author,url,payload,409);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM science_resources WHERE origin_source_id=?",Integer.class,origin.get("id"))).isOne();
        call(as(reader,get("/api/v1/science/resources/"+draft.path("id").asText())),404);
    }

    @org.junit.jupiter.api.io.TempDir static java.nio.file.Path directory;
    @DynamicPropertySource static void storage(DynamicPropertyRegistry p){p.add("tcm.storage.source-directory",()->directory.toString());}
    @Autowired MockMvc mvc; @Autowired ObjectMapper json; @Autowired JdbcTemplate db;
    @Autowired PasswordEncoder encoder; @Autowired org.mybatis.spring.SqlSessionTemplate sqlSession; @Autowired SourceJobs jobs;
    record User(long id,String token){}
    User user(String role)throws Exception{
        String name="sc_"+UUID.randomUUID().toString().replace("-","");
        db.update("INSERT INTO sys_users(username,password_hash,nickname) VALUES(?,?,?)",name,encoder.encode("TestPass891!"),"科普测试");
        long id=db.queryForObject("SELECT id FROM sys_users WHERE username=?",Long.class,name);
        db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code IN ('LEARNER',?)",id,role);sqlSession.clearCache();
        return new User(id,call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/auth/login").contentType("application/json").content(json.writeValueAsString(Map.of("username",name,"password","TestPass891!"))),200).path("accessToken").asText());
    }
    MockHttpServletRequestBuilder as(User u,MockHttpServletRequestBuilder b){return b.header("Authorization","Bearer "+u.token());}
    JsonNode call(MockHttpServletRequestBuilder b,int code)throws Exception{var response=mvc.perform(b).andReturn();if(response.getResponse().getStatus()==500&&response.getResolvedException()!=null){for(var frame:response.getResolvedException().getStackTrace())if(frame.getClassName().startsWith("cn.tcm.platform"))System.err.println("SCIENCE_FAILURE_FRAME "+frame);}assertThat(response.getResponse().getStatus()).isEqualTo(code);return json.readTree(response.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");}
    JsonNode post(User u,String path,Map<String,?> body,int code)throws Exception{return call(as(u,org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path).contentType("application/json").content(json.writeValueAsString(body))),code);}
    String upload(User u,String text)throws Exception{return call(as(u,multipart("/api/v1/science/files").file(new MockMultipartFile("file","science.txt","text/plain",text.getBytes(StandardCharsets.UTF_8)))),200).path("id").asText();}
    Map<String,Object> input(String file){return Map.of("fileId",file,"title","科普书籍","rights",Map.of("licenseType","AUTHORIZED","copyrightSource","测试作者","authorizationScope","科普阅读与下载","publicReadingAllowed",true,"publicDownloadAllowed",true));}
    JsonNode create(User u,String file)throws Exception{return post(u,"/api/v1/science/resources",input(file),200);}
    JsonNode reading()throws Exception{return json.readTree("""
        {"schemaVersion":2,"format":"TXT","layoutMode":"REFLOWABLE","overallOutcome":"SUCCEEDED","capabilities":{"textSelectable":true},"availableReadingModes":["PLAIN_TEXT"],"metadata":{},"outline":[],"warnings":[],"stages":{},"units":[{"unitNo":1,"unitType":"TEXT_SECTION","title":"全文","sourcePath":"","nodes":[{"type":"paragraph","id":"u1-b1","children":[{"type":"text","text":"科普阅读快照"}]}],"blocks":[{"blockNo":1,"localId":"u1-b1","text":"科普阅读快照"}],"capabilities":{"searchable":true,"textSelectable":true},"availableReadingModes":["PLAIN_TEXT"],"warnings":[]}],"assets":[]}
        """);}
    SourceParser.DocumentResult result()throws Exception{return new SourceParser.DocumentResult(List.of(new SourceProcessing.ParsedSegment(1,null,null,"科普阅读快照")),reading(),List.of());}
    SourceProcessing.Lease process(User u,JsonNode resource)throws Exception{
        var job=post(u,"/api/v1/science/resources/"+resource.path("id").asText()+"/process",Map.of(),200);
        var duplicate=post(u,"/api/v1/science/resources/"+resource.path("id").asText()+"/process",Map.of(),200);
        assertThat(duplicate.path("productId").asText()).isEqualTo(job.path("productId").asText());assertThat(duplicate.path("jobId").asText()).isEqualTo(job.path("jobId").asText());
        // Existing fixtures/queued background work must not affect this test's claim order.
        var lease=jobs.claim(job.path("jobId").asLong());assertThat(lease).isNotNull();assertThat(lease.id()).isEqualTo(job.path("jobId").asLong());return lease;
    }
    @Test void scienceOnlyClaimHeartbeatInputCompleteWithoutHiddenSourceAndRejectsLateOrWrongTarget()throws Exception{
        var owner=user("CONTRIBUTOR");long before=db.queryForObject("SELECT COUNT(*) FROM source_documents",Long.class);
        String text="科普独立文件 "+UUID.randomUUID(),file=upload(owner,text);var resource=create(owner,file);var lease=process(owner,resource);
        assertThat(jobs.heartbeat(lease)).isTrue();
        var response=mvc.perform(get("/internal/v1/source-inputs/"+lease.id()).header("X-Internal-Token","science-process-test").header("X-Job-Run-Token",lease.runToken())).andExpect(status().isOk()).andReturn().getResponse();
        assertThat(response.getContentAsByteArray()).isEqualTo(text.getBytes(StandardCharsets.UTF_8));
        var forged=new SourceProcessing.Lease(lease.id(),42,42,lease.runToken(),"PARSE");assertThat(jobs.heartbeat(forged)).isFalse();assertThat(jobs.completeDocument(forged,result(),null)).isFalse();
        assertThat(jobs.completeDocument(lease,result(),null)).isTrue();assertThat(jobs.completeDocument(lease,result(),null)).isFalse();assertThat(jobs.heartbeat(lease)).isFalse();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM source_documents",Long.class)).isEqualTo(before);
        call(as(owner,get("/api/v1/science/resources/"+resource.path("id").asText()+"/reader")),200);
    }
    @Test void privateObjectsAndFileGrantsStaySeparateAndDraftCannotBePublished()throws Exception{
        var owner=user("CONTRIBUTOR");var other=user("CONTRIBUTOR");var learner=user("LEARNER");String file=upload(owner,"共享文件 "+UUID.randomUUID());var r=create(owner,file);String path="/api/v1/science/resources/"+r.path("id").asText();
        post(other,"/api/v1/science/resources",input(file),404);post(learner,"/api/v1/science/resources",input(file),403);
        call(as(other,get(path)),404);call(as(other,get(path+"/reader")),404);call(as(other,get(path+"/file")),404);
        post(owner,path+"/publish",Map.of(),403);post(owner,path+"/submit",Map.of(),400);
        assertThat(r.path("publicationState").asText()).isEqualTo("DRAFT");assertThat(r.path("reviewState").asText()).isEqualTo("DRAFT");
    }
    @Test void expiryAndNewRevisionRevokeOldScienceLease()throws Exception{
        var u=user("CONTRIBUTOR");var r=create(u,upload(u,"过期科普 "+UUID.randomUUID()));var lease=process(u,r);
        db.update("UPDATE async_jobs SET lease_until=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND WHERE id=?",lease.id());assertThat(jobs.heartbeat(lease)).isFalse();assertThat(jobs.completeDocument(lease,result(),null)).isFalse();
        db.update("UPDATE async_jobs SET lease_until=UTC_TIMESTAMP(3)+INTERVAL 90 SECOND WHERE id=?",lease.id());
        var replacement=new HashMap<>(input(upload(u,"新修订 "+UUID.randomUUID())));replacement.put("expectedRevisionId",r.path("revisionId").asText());
        post(u,"/api/v1/science/resources/"+r.path("id").asText()+"/revisions",replacement,200);
        assertThat(jobs.heartbeat(lease)).isFalse();assertThat(jobs.completeDocument(lease,result(),null)).isFalse();
        mvc.perform(get("/internal/v1/source-inputs/"+lease.id()).header("X-Internal-Token","science-process-test").header("X-Job-Run-Token",lease.runToken())).andExpect(status().isNotFound());
    }
    @Test void sameFileSourceProductIsReusableButRightsStateAndProgressRemainIndependent()throws Exception{
        var u=user("CONTRIBUTOR");String text="双用途文件 "+UUID.randomUUID(),file=upload(u,text);
        var source=post(u,"/api/v1/source-documents",Map.of("fileId",file,"title","知识来源","sourceType","BOOK"),200);String doc=source.path("id").asText();
        var parse=post(u,"/api/v1/source-documents/"+doc+"/parse",Map.of(),200);
        long job=db.queryForObject("SELECT id FROM async_jobs WHERE document_id=? AND job_type='PARSE' ORDER BY id DESC LIMIT 1",Long.class,doc);
        var sourceLease=jobs.claim(job);assertThat(sourceLease.documentId()).isEqualTo(Long.parseLong(doc));assertThat(jobs.heartbeat(sourceLease)).isTrue();assertThat(jobs.completeDocument(sourceLease,result(),null)).isTrue();
        long edition=db.queryForObject("SELECT active_reading_edition_id FROM source_documents WHERE id=?",Long.class,doc);
        var r=create(u,file);String path="/api/v1/science/resources/"+r.path("id").asText();var reused=post(u,path+"/process",Map.of(),200);
        assertThat(reused.path("status").asText()).isEqualTo("SUCCEEDED");assertThat(reused.path("jobId").isNull()).isTrue();
        var reader=call(as(u,get(path+"/reader")),200);String eid=reader.path("edition").path("id").asText();
        assertThat(db.queryForObject("SELECT active_reading_edition_id FROM source_documents WHERE id=?",String.class,doc)).isEqualTo(eid);
        String uid=reader.path("units").get(0).path("id").asText();String block=db.queryForObject("SELECT id FROM source_reading_blocks WHERE edition_id=?",String.class,eid);
        var progress=Map.of("editionId",eid,"unitId",uid,"blockId",block,"offset",2,"readingMode","PLAIN_TEXT","fontSize",20);
        call(as(u,put(path+"/reading-progress").contentType("application/json").content(json.writeValueAsString(progress))),200);
        call(as(u,get("/api/v1/science/reading-history?limit=0")),400);
        assertThat(call(as(u,get("/api/v1/science/reading-history")),200).toString()).doesNotContain("revisionId");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM source_reading_progress WHERE document_id=?",Long.class,doc)).isZero();
        call(as(u,put(path+"/reading-progress").contentType("application/json").content(json.writeValueAsString(progress))),409);
        db.update("UPDATE source_documents SET availability='SUSPENDED',public_reading_allowed=0,public_download_allowed=0 WHERE id=?",doc);
        call(as(u,get(path+"/reader")),200);mvc.perform(as(u,get(path+"/file"))).andExpect(status().isOk());
        assertThat(call(as(u,get(path)),200).path("publicationState").asText()).isEqualTo("DRAFT");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM file_objects WHERE id=?",Long.class,file)).isEqualTo(1L);
    }
    @Test void sameOriginalDifferentTargetsCannotOverwriteEachOthersProductsAndWrongRevisionCannotHeartbeat()throws Exception{
        var u=user("CONTRIBUTOR");String file=upload(u,"多目标 "+UUID.randomUUID());var a=create(u,file);var b=create(u,file);
        var first=process(u,a);var second=process(u,b);assertThat(first.productId()).isNotEqualTo(second.productId());
        var forged=new SourceProcessing.Lease(first.id(),0,0,first.runToken(),"SCIENCE_PROCESS",second.scienceRevisionId(),first.productId());
        assertThat(jobs.heartbeat(forged)).isFalse();assertThat(jobs.completeDocument(forged,result(),null)).isFalse();
        assertThat(jobs.completeDocument(first,result(),null)).isTrue();assertThat(jobs.validLease(second)).isTrue();
        assertThat(db.queryForObject("SELECT status FROM file_processing_products WHERE id=?",String.class,second.productId())).isEqualTo("RUNNING");
        assertThat(jobs.completeDocument(second,result(),null)).isTrue();
        String ae=call(as(u,get("/api/v1/science/resources/"+a.path("id").asText()+"/reader")),200).path("edition").path("id").asText();
        String be=call(as(u,get("/api/v1/science/resources/"+b.path("id").asText()+"/reader")),200).path("edition").path("id").asText();assertThat(ae).isNotEqualTo(be);
        String unit=db.queryForObject("SELECT id FROM source_reading_units WHERE edition_id=?",String.class,ae);
        call(as(u,get("/api/v1/science/resources/"+b.path("id").asText()+"/reader/units/"+unit)),404);
        // Fixed processing-version mismatch cannot be reused, even when the original is identical.
        db.update("UPDATE file_processing_products SET processor_version='legacy-test' WHERE id IN (?,?)",first.productId(),second.productId());
        var c=create(u,file);var third=process(u,c);assertThat(third.productId()).isNotIn(first.productId(),second.productId());
    }
    @Test void scienceLeaseRetryUsesNewTokenAndOldAttemptCannotReturn()throws Exception{
        var u=user("CONTRIBUTOR");var r=create(u,upload(u,"租约接替 "+UUID.randomUUID()));var lease=process(u,r);
        db.update("UPDATE async_jobs SET lease_until=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND WHERE id=?",lease.id());
        var next=jobs.claim(lease.id());assertThat(next.id()).isEqualTo(lease.id());assertThat(next.runToken()).isNotEqualTo(lease.runToken());
        assertThat(jobs.completeDocument(lease,result(),null)).isFalse();assertThat(jobs.heartbeat(lease)).isFalse();assertThat(jobs.completeDocument(next,result(),null)).isTrue();
        assertThat(db.queryForObject("SELECT status FROM async_job_attempts WHERE job_id=? AND run_token=?",String.class,lease.id(),lease.runToken())).isEqualTo("EXPIRED");
    }
    @Test void scienceSubmissionDoesNotBorrowSourcePermissionAndOldTokenLosesWritePermission()throws Exception{
        var u=user("CONTRIBUTOR");String role="SC_TEST_"+UUID.randomUUID().toString().replace("-","").substring(0,16);
        db.update("INSERT INTO sys_roles(code,name) VALUES(?,?)",role,"Science fixture");long rid=db.queryForObject("SELECT id FROM sys_roles WHERE code=?",Long.class,role);
        db.update("INSERT INTO sys_role_permissions(role_id,permission_id) SELECT ?,id FROM sys_permissions WHERE code='science:submit'",rid);
        db.update("DELETE ur FROM sys_user_roles ur JOIN sys_roles r ON r.id=ur.role_id WHERE ur.user_id=? AND r.code='CONTRIBUTOR'",u.id());db.update("INSERT INTO sys_user_roles(user_id,role_id) VALUES(?,?)",u.id(),rid);sqlSession.clearCache();
        String file=upload(u,"仅科普权限 "+UUID.randomUUID());var r=create(u,file);
        mvc.perform(as(u,multipart("/api/v1/files").file(new MockMultipartFile("file","source.txt","text/plain","source".getBytes(StandardCharsets.UTF_8))))).andExpect(status().isForbidden());
        db.update("DELETE FROM sys_user_roles WHERE user_id=? AND role_id=?",u.id(),rid);sqlSession.clearCache();
        post(u,"/api/v1/science/resources/"+r.path("id").asText()+"/process",Map.of(),403);
    }
    @Test void pendingSourceAndScienceTasksForSameOriginalCannotOverwriteBusinessPointers()throws Exception{
        var u=user("CONTRIBUTOR");String file=upload(u,"并行双用途 "+UUID.randomUUID());
        var source=post(u,"/api/v1/source-documents",Map.of("fileId",file,"title","独立来源","sourceType","BOOK"),200);String doc=source.path("id").asText();
        post(u,"/api/v1/source-documents/"+doc+"/parse",Map.of(),200);long job=db.queryForObject("SELECT id FROM async_jobs WHERE document_id=? AND job_type='PARSE'",Long.class,doc);
        var resource=create(u,file);var scientific=process(u,resource);assertThat(jobs.completeDocument(scientific,result(),null)).isTrue();
        assertThat(db.queryForObject("SELECT active_reading_edition_id FROM source_documents WHERE id=?",Long.class,doc)).isNull();
        long edition=db.queryForObject("SELECT reading_edition_id FROM file_processing_products WHERE id=?",Long.class,scientific.productId());
        db.update("UPDATE async_jobs SET available_at=UTC_TIMESTAMP(3) WHERE id=?",job);var sourceLease=jobs.claim(job);assertThat(sourceLease.id()).isEqualTo(job);assertThat(sourceLease.scienceRevisionId()).isNull();assertThat(jobs.completeDocument(sourceLease,result(),null)).isTrue();
        assertThat(db.queryForObject("SELECT active_reading_edition_id FROM source_documents WHERE id=?",Long.class,doc)).isNotEqualTo(edition);
        assertThat(db.queryForObject("SELECT reading_edition_id FROM file_processing_products WHERE id=?",Long.class,scientific.productId())).isEqualTo(edition);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM document_parse_runs WHERE document_id=?",Long.class,doc)).isEqualTo(1L);
    }
}
