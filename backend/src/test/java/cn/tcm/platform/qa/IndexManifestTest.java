package cn.tcm.platform.qa;

import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.Test;
import java.nio.file.*;
import static org.assertj.core.api.Assertions.*;

class IndexManifestTest {
    @Test void codePointCanonicalBytesAndHashesMatchPython() throws Exception {
        var type=Class.forName("cn.tcm.platform.qa.domain.IndexManifest");var json=new ObjectMapper();
        for(var example:json.readTree(Path.of("../contracts/fixtures/qa-index-v2/canonical.json").toFile())){
            assertThat(type.getMethod("canonical",JsonNode.class).invoke(null,example.get("input"))).isEqualTo(example.path("canonical").asText());
            assertThat(type.getMethod("hash",JsonNode.class).invoke(null,example.get("input"))).isEqualTo(example.path("hash").asText());
            if(example.has("contentHash")){assertThat(type.getMethod("contentHash",JsonNode.class).invoke(null,example.get("input"))).isEqualTo(example.path("contentHash").asText());assertThat(type.getMethod("factHash",JsonNode.class).invoke(null,example.get("input"))).isEqualTo(example.path("factHash").asText());}
        }
        assertThatThrownBy(()->type.getMethod("canonical",JsonNode.class).invoke(null,json.readTree("{\"bad\":1.5}"))).hasCauseInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->type.getMethod("canonical",JsonNode.class).invoke(null,json.readTree("\"\\ud800\""))).hasCauseInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->type.getMethod("canonical",JsonNode.class).invoke(null,json.readTree("{\"\\ud800\":1}"))).hasCauseInstanceOf(IllegalArgumentException.class);
    }
}
