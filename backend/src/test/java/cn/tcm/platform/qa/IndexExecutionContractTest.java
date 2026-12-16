package cn.tcm.platform.qa;

import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.Test;
import java.nio.file.*;
import static org.assertj.core.api.Assertions.*;

class IndexExecutionContractTest {
    @Test void sharedWireFixturesAreStrictAndRoundTrip() throws Exception {
        var type=Class.forName("cn.tcm.platform.qa.domain.IndexExecutionContracts");var json=new ObjectMapper();
        for(var example:json.readTree(Path.of("../contracts/fixtures/qa-index-v2/wire.json").toFile())) {
            var method=type.getMethod(example.path("kind").asText(),JsonNode.class);
            if(example.path("valid").asBoolean()){JsonNode actual=json.valueToTree(method.invoke(null,example.get("input")));assertThat(actual).as(example.path("name").asText()).isEqualTo(example.get("input"));}
            else assertThatThrownBy(()->method.invoke(null,example.get("input"))).as(example.path("name").asText()).hasCauseInstanceOf(IllegalArgumentException.class);
        }
    }
    @Test void foreignAttemptOrBatchContextIsRejected() throws Exception {
        var type=Class.forName("cn.tcm.platform.qa.domain.IndexExecutionContracts");var json=new ObjectMapper();
        var request=json.readTree(Path.of("../contracts/fixtures/qa-index-v2/wire.json").toFile()).get(0).get("input");
        var method=type.getMethod("requireContext",JsonNode.class,JsonNode.class);
        method.invoke(null,request,request);
        var longCounts=request.deepCopy();((com.fasterxml.jackson.databind.node.ObjectNode)longCounts).put("attemptNo",1L).put("batchCount",1L);method.invoke(null,request,longCounts);
        for(String key:java.util.List.of("artifactId","jobId","attemptNo","generation","channel","configHash","contentHash","factHash","batchCount")){
            var changed=request.deepCopy();((com.fasterxml.jackson.databind.node.ObjectNode)changed).set(key,json.valueToTree(key.equals("attemptNo")||key.equals("batchCount")?99:"foreign"));
            assertThatThrownBy(()->method.invoke(null,request,changed)).hasCauseInstanceOf(IllegalArgumentException.class);
        }
    }
    @Test void validIndividualQuotesCannotExceedWholeBatchBudget()throws Exception {
        var json=new ObjectMapper();var request=(com.fasterxml.jackson.databind.node.ObjectNode)json.readTree(Path.of("../contracts/fixtures/qa-index-v2/wire.json").toFile()).get(1).get("input").deepCopy();
        var template=(com.fasterxml.jackson.databind.node.ObjectNode)request.get("chunks").get(1).deepCopy();String quote="汉".repeat(20000);template.put("quoteText",quote).put("quoteHash",cn.tcm.platform.qa.domain.IndexManifest.textHash(quote));
        var chunks=json.createArrayNode();for(int i=0;i<64;i++)chunks.add(template.deepCopy().put("chunkKey","f"+i));request.set("chunks",chunks);request.put("batchHash",cn.tcm.platform.qa.domain.IndexManifest.batchHash(request));
        assertThatThrownBy(()->cn.tcm.platform.qa.domain.IndexExecutionContracts.upsert(request)).isInstanceOf(IllegalArgumentException.class);
    }
}
