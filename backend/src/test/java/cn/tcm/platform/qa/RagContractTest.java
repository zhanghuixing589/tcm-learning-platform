package cn.tcm.platform.qa;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class RagContractTest {
    @Test void bothLanguagesUseIdenticalPositiveAndNegativeFixtures() throws Exception {
        Class<?> contracts;
        try { contracts=Class.forName("cn.tcm.platform.qa.domain.RagContracts"); }
        catch(ClassNotFoundException e) { fail("QA contract is not implemented"); return; }
        var json=new ObjectMapper();
        var method=contracts.getMethod("upsert",com.fasterxml.jackson.databind.JsonNode.class);
        for(var example:json.readTree(Path.of("../contracts/fixtures/qa-v1/upsert.json").toFile())) {
            if(example.path("valid").asBoolean()) {
                com.fasterxml.jackson.databind.JsonNode actual=json.valueToTree(method.invoke(null,example.get("input")));
                assertThat(actual).as(example.path("name").asText()).isEqualTo(example.get("input"));
            }
            else assertThatThrownBy(()->method.invoke(null,example.get("input"))).as(example.path("name").asText()).hasCauseInstanceOf(IllegalArgumentException.class);
        }
    }
    @Test void removeAndRetrieveUseTheSameControlledFixtures()throws Exception {
        var type=Class.forName("cn.tcm.platform.qa.domain.RagContracts");var json=new ObjectMapper();
        for(String kind:java.util.List.of("remove","retrieve","index-result","remove-result","retrieve-result")){
            String symbol=java.util.Map.of("index-result","indexResult","remove-result","removeResult","retrieve-result","retrieveResult").getOrDefault(kind,kind);
            var method=type.getMethod(symbol,com.fasterxml.jackson.databind.JsonNode.class);
            for(var example:json.readTree(Path.of("../contracts/fixtures/qa-v1/"+kind+".json").toFile())){
                if(example.path("valid").asBoolean()){
                    com.fasterxml.jackson.databind.JsonNode actual=json.valueToTree(method.invoke(null,example.get("input")));
                    assertThat(actual).isEqualTo(example.get("input"));
                }
                else assertThatThrownBy(()->method.invoke(null,example.get("input"))).hasCauseInstanceOf(IllegalArgumentException.class);
            }
        }
    }
}
