package cn.tcm.platform.qa;

import cn.tcm.platform.qa.application.*;
import cn.tcm.platform.qa.infrastructure.*;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.core.env.Environment;
import java.time.Instant;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@AutoConfigureMockMvc(print=org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint.NONE)
class IndexInternalApiIntegrationTest extends IndexBusinessFixture {
    @Autowired MockMvc mvc;@Autowired Environment env;@Autowired IndexJobs jobs;@Autowired IndexOutbox outbox;@Autowired IndexDispatchRepository dispatch;
    IndexJobs.Lease lease;String path;ObjectNode body;
    @BeforeEach void prepareRequest()throws Exception {
        generation();targets.commit(target,1,manifests.prepare(REVISION));String hash=db.queryForObject("SELECT config_hash FROM rag_index_generations WHERE id=?",String.class,generation);
        long job=outbox.enqueueBuild("VECTOR_INDEX",target,1,Instant.now().minusSeconds(1));
        var message=(ObjectNode)json.readTree(db.queryForObject("SELECT payload FROM async_jobs WHERE id=?",String.class,job));message.remove(java.util.List.of("contractVersion","configHash"));var slot=db.queryForMap("SELECT * FROM rag_index_dispatches WHERE job_id=?",job);
        message.put("schemaVersion",1).put("jobId",Long.toString(job)).put("dispatchId",slot.get("id").toString()).put("dispatchVersion",((Number)slot.get("dispatch_version")).longValue());
        lease=jobs.claim(message,"1-0","callback",hash).lease();path="/internal/v1/index-jobs/"+job+"/validate";
        var a=db.queryForMap("SELECT * FROM rag_index_artifacts WHERE id=?",lease.artifactId());
        body=json.createObjectNode().put("operation","seal").put("contractVersion",2).put("jobId",Long.toString(job)).put("attemptNo",1).put("generation",db.queryForObject("SELECT generation FROM rag_index_generations WHERE id=?",String.class,generation)).put("artifactId",lease.artifactId().toString()).put("channel","VECTOR").put("configHash",hash).put("contentHash",a.get("content_hash").toString()).put("factHash",a.get("fact_hash").toString()).put("batchCount",1);
    }
    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request(String value){return post(path).contentType("application/json").header("X-Internal-Token",env.getRequiredProperty("tcm.ai.internal-token")).header("X-Job-Run-Token",lease.runToken()).content(value);}
    @Test void applicationAndLiveTokenAreRequiredBeforeMalformedBody()throws Exception {
        mvc.perform(post(path).contentType("application/json").content("{"+"x".repeat(17000))).andExpect(status().isUnauthorized());
        mvc.perform(post(path).header("X-Internal-Token",env.getRequiredProperty("tcm.ai.internal-token")).content("{"+"x".repeat(17000))).andExpect(status().isNotFound());
        mvc.perform(request("{"+"x".repeat(17000))).andExpect(status().isBadRequest());
        mvc.perform(request("{")).andExpect(status().isBadRequest());
        mvc.perform(post("/internal/v1/index-jobs/0"+lease.jobId()+"/validate").header("X-Job-Run-Token",lease.runToken()).content(body.toString())).andExpect(status().isUnauthorized());
    }
    @Test void validContextReturnsOnlyOwnStorageAndRejectsLateTokenForeignArtifactOrBatch()throws Exception {
        mvc.perform(request(body.toString())).andExpect(status().isOk()).andExpect(jsonPath("$.data.storageKey").isString()).andExpect(jsonPath("$.data.runToken").doesNotExist());
        body.put("operation","upsert").put("batchNo",1).put("batchHash","f".repeat(64));mvc.perform(request(body.toString())).andExpect(status().isConflict());
        body.put("artifactId","999999");mvc.perform(request(body.toString())).andExpect(status().isNotFound());
        assertThat(jobs.retry(lease)).isTrue();mvc.perform(request(body.toString())).andExpect(status().isNotFound());
    }
    @Test void unknownFieldsAndCrossJobFailAndOrdinaryUserCannotBypassInternalIdentity()throws Exception {
        body.put("extra","bad");mvc.perform(request(body.toString())).andExpect(status().isBadRequest());body.remove("extra");
        body.put("jobId","999999");mvc.perform(request(body.toString())).andExpect(status().isNotFound());
        mvc.perform(post("/internal/v1/index-jobs/1/arbitrary")).andExpect(status().isUnauthorized());
    }
}
