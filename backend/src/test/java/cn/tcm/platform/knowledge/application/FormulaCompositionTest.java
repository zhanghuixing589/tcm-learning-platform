package cn.tcm.platform.knowledge.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.mock;

class FormulaCompositionTest {
    // An empty dictionary isolates the transcription rules from publication and any external database.
    private final HerbMatches herbs=new HerbMatches(new ContentSupport(mock(JdbcTemplate.class)));

    @Test void bracketsAndMixedUnitsKeepTheirOriginalOrder(){
        var parts=FormulaComposition.parse("甲（另制【说明，未拆】）1钱半；乙、丙各3分\n丁0.25克。",herbs);
        assertThat(parts).extracting(FormulaComposition.Part::name)
            .containsExactly("甲（另制【说明，未拆】）","乙","丙","丁");
        assertThat(parts).extracting(FormulaComposition.Part::doseText)
            .containsExactly("（另制【说明，未拆】）1钱半","","各3分","0.25克");
        assertThat(parts.get(2).doseValue()).isNull();
        assertThat(parts.get(3).doseValue()).isEqualByComparingTo("0.25");
        assertThatThrownBy(()->FormulaComposition.parse("甲（制]",herbs)).isInstanceOf(ApiException.class);
    }

    @Test
    @EnabledIfEnvironmentVariable(named="TCM_IMPORT_PARSE_ONLY",matches=".+")
    void inventoryLocalCompositionColumnWithoutPersistence() throws Exception {
        try(var in=Files.newInputStream(Path.of(System.getenv("TCM_IMPORT_PARSE_ONLY")))){
            var file=ImportFile.read(new MockMultipartFile("file","input.zip",null,in));
            int column=file.headers().indexOf("composition");
            assertThat(column).isNotNegative();
            int empty=0, parsed=0, correction=0, parts=0, numeric=0, check=0;
            for(var cells:file.rows()){
                if(column>=cells.size()||cells.get(column).isBlank()){empty++;continue;}
                try{
                    var result=FormulaComposition.parse(cells.get(column),herbs);
                    parsed++;
                    parts+=result.size();
                    for(var part:result){
                        if(part.doseValue()!=null)numeric++;
                        if(part.checkDose())check++;
                    }
                }catch(ApiException e){
                    if(e.status!=400)throw e;
                    correction++;
                }
            }
            assertThat(empty+parsed+correction).isEqualTo(file.rows().size());
            System.out.printf("K3 aggregate only: rows=%d blank=%d parsed=%d correction=%d parts=%d numeric=%d check=%d%n",
                file.rows().size(),empty,parsed,correction,parts,numeric,check);
        }
    }
}
