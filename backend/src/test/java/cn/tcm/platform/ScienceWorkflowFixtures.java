package cn.tcm.platform;

import cn.tcm.platform.source.application.SourceJobs;
import cn.tcm.platform.source.domain.SourceProcessing;
import cn.tcm.platform.source.infrastructure.SourceParser;

import com.fasterxml.jackson.databind.*;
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
abstract class ScienceWorkflowFixtures {
    static final java.nio.file.Path directory;
    static{try{directory=java.nio.file.Files.createTempDirectory("science-p4-");}catch(Exception e){throw new ExceptionInInitializerError(e);}}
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
    Map<String,Object> input(String file){return Map.of("fileId",file,"title","Science fixture "+UUID.randomUUID(),"rights",Map.of("licenseType","AUTHORIZED","copyrightSource","测试作者","authorizationScope","科普阅读与下载","publicReadingAllowed",true,"publicDownloadAllowed",true));}
    JsonNode create(User u,String file)throws Exception{return post(u,"/api/v1/science/resources",input(file),200);}
    JsonNode reading()throws Exception{return json.readTree("""
        {"schemaVersion":2,"format":"TXT","layoutMode":"REFLOWABLE","overallOutcome":"SUCCEEDED","capabilities":{"textSelectable":true},"availableReadingModes":["PLAIN_TEXT"],"metadata":{},"outline":[],"warnings":[],"stages":{},"units":[{"unitNo":1,"unitType":"TEXT_SECTION","title":"全文","sourcePath":"","nodes":[{"type":"paragraph","id":"u1-b1","children":[{"type":"text","text":"科普阅读快照"}]}],"blocks":[{"blockNo":1,"localId":"u1-b1","text":"科普阅读快照"}],"capabilities":{"searchable":true,"textSelectable":true},"availableReadingModes":["PLAIN_TEXT"],"warnings":[]}],"assets":[]}
        """);}
    SourceParser.DocumentResult result()throws Exception{return new SourceParser.DocumentResult(List.of(new SourceProcessing.ParsedSegment(1,null,null,"科普阅读快照")),reading(),List.of());}
    SourceProcessing.Lease process(User u,JsonNode resource)throws Exception{
        var job=post(u,"/api/v1/science/resources/"+resource.path("id").asText()+"/process",Map.of(),200);
        var duplicate=post(u,"/api/v1/science/resources/"+resource.path("id").asText()+"/process",Map.of(),200);
        assertThat(duplicate.path("productId").asText()).isEqualTo(job.path("productId").asText());assertThat(duplicate.path("jobId").asText()).isEqualTo(job.path("jobId").asText());
        var lease=jobs.claim(job.path("jobId").asLong());assertThat(lease).isNotNull();assertThat(lease.id()).isEqualTo(job.path("jobId").asLong());return lease;
    }
    JsonNode ready(User u,String text)throws Exception{
        var r=create(u,upload(u,text+UUID.randomUUID()));var lease=process(u,r);
        var tree=(com.fasterxml.jackson.databind.node.ObjectNode)reading();var unit=(com.fasterxml.jackson.databind.node.ObjectNode)tree.path("units").get(0);
        ((com.fasterxml.jackson.databind.node.ObjectNode)unit.path("nodes").get(0).path("children").get(0)).put("text",text);
        ((com.fasterxml.jackson.databind.node.ObjectNode)unit.path("blocks").get(0)).put("text",text);
        assertThat(jobs.completeDocument(lease,new SourceParser.DocumentResult(List.of(new SourceProcessing.ParsedSegment(1,null,null,text)),tree,List.of()),null)).isTrue();
        return call(as(u,get("/api/v1/science/resources/"+r.path("id").asText())),200);
    }
    JsonNode submit(User u,JsonNode r)throws Exception{return post(u,"/api/v1/science/resources/"+r.path("id").asText()+"/submit",Map.of("revisionId",r.path("revisionId").asText(),"lockVersion",r.path("lockVersion").asInt()),200);}
    String task(JsonNode r,String purpose){return db.queryForObject("SELECT id FROM review_tasks WHERE science_revision_id=? AND science_review_type=? ORDER BY id DESC LIMIT 1",String.class,r.path("revisionId").asLong(),purpose);}
    JsonNode detail(User u,String task)throws Exception{return call(as(u,get("/api/v1/reviews/"+task)),200);}
    JsonNode claim(User u,String task)throws Exception{return post(u,"/api/v1/reviews/"+task+"/claim",Map.of("lockVersion",detail(u,task).path("lockVersion").asInt()),200);}
    JsonNode risk(User u,JsonNode r,String risk,int code)throws Exception{return post(u,"/api/v1/science/resources/"+r.path("id").asText()+"/risk",Map.of("revisionId",r.path("revisionId").asText(),"lockVersion",r.path("lockVersion").asInt(),"riskLevel",risk,"basis","Read entire frozen content","exemptionReason","History without medical judgment"),code);}
    JsonNode decide(User u,String task,String decision,int code)throws Exception{return post(u,"/api/v1/reviews/"+task+"/decisions",Map.of("lockVersion",detail(u,task).path("lockVersion").asInt(),"decision",decision,"note","Frozen version checked"),code);}
    JsonNode current(User u,JsonNode r)throws Exception{return call(as(u,get("/api/v1/science/resources/"+r.path("id").asText())),200);}
    JsonNode approvedLow(User owner,User operator)throws Exception{var r=submit(owner,ready(owner,"中医历史与文化人物文献介绍"));String task=task(r,"OPERATIONS");claim(operator,task);risk(operator,r,"LOW",200);decide(operator,task,"APPROVED",200);return current(owner,r);}
    JsonNode publish(User operator,JsonNode r,int code)throws Exception{return post(operator,"/api/v1/science/resources/"+r.path("id").asText()+"/publish",Map.of("revisionId",r.path("revisionId").asText(),"lockVersion",r.path("lockVersion").asInt()),code);}
    String authorize(User reviewer,String task)throws Exception{
        var admin=user("ADMIN");String code="p4-"+UUID.randomUUID().toString().replace("-","");
        var domain=post(admin,"/api/v1/admin/professional/domains",Map.of("code",code,"name","Science medical fixture "+code,"keywords",List.of(),"active",true),201);
        String domainId=domain.path("id").asText();grant(admin,reviewer,domainId);
        return domainId;
    }
    void grant(User admin,User reviewer,String domain)throws Exception{post(admin,"/api/v1/admin/professional/authorizations",Map.of("userId",Long.toString(reviewer.id()),"domainId",domain,"operation","SCIENCE_REVIEW","startsAt",java.time.Instant.now().minusSeconds(3600).toString(),"expiresAt",java.time.Instant.now().plusSeconds(86400).toString(),"status","ACTIVE","evidence","Verified synthetic scope","reason","Science workflow fixture"),201);}
    void confirm(User reviewer,String task,List<String> domains)throws Exception{post(reviewer,"/api/v1/reviews/"+task+"/professional-confirmation",Map.of("domainIds",domains,"lockVersion",detail(reviewer,task).path("professional").path("lockVersion").asInt(),"note","Read all frozen subject matter"),200);}
    JsonNode refer(User operator,User owner,JsonNode r)throws Exception{return post(operator,"/api/v1/science/resources/"+r.path("id").asText()+"/professional-referral",Map.of("revisionId",r.path("revisionId").asText(),"lockVersion",current(owner,r).path("lockVersion").asInt()),200);}
    JsonNode takedown(User operator,JsonNode r,String category)throws Exception{return post(operator,"/api/v1/science/resources/"+r.path("id").asText()+"/takedown",Map.of("revisionId",r.path("revisionId").asText(),"lockVersion",r.path("lockVersion").asInt(),"reason","Specific takedown reason","basis","Specific verifiable handling basis","category",category,"impactScope",List.of("READ","DOWNLOAD")),200);}

}
