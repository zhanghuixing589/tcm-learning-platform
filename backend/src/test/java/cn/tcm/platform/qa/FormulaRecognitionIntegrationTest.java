package cn.tcm.platform.qa;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.qa.application.FormulaRecognition;
import cn.tcm.platform.qa.application.RetrievalService;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc(print=MockMvcPrint.NONE)
class FormulaRecognitionIntegrationTest extends IndexBusinessFixture {
    @Autowired FormulaRecognition formulas;
    @Autowired RetrievalService retrieval;
    @Autowired MockMvc mvc;
    @Autowired PasswordEncoder passwords;

    @BeforeEach void prepareHerbs(){
        db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code='LEARNER'",OWNER);
        db.update("UPDATE knowledge_revision_names SET knowledge_type='FORMULA' WHERE revision_id=?",REVISION);
        db.update("UPDATE knowledge_entries SET knowledge_type='FORMULA' WHERE resource_id=?",RESOURCE);
        for(int i=1;i<=3;i++){
            long resource=82000+i,revision=83000+i;
            String name=List.of("甲草","乙草","丙草").get(i-1);
            db.update("INSERT INTO content_resources(id,resource_type,owner_id) VALUES(?,'KNOWLEDGE',?)",resource,OWNER);
            db.update("INSERT INTO knowledge_entries(resource_id,knowledge_type,canonical_name) VALUES(?,'HERB',?)",resource,name);
            db.update("INSERT INTO content_revisions(id,resource_id,version_no,title,body,created_by,revision_state) VALUES(?,?,1,?,'fixture',?,'APPROVED')",revision,resource,name,OWNER);
            db.update("INSERT INTO knowledge_revision_names(revision_id,knowledge_type,canonical_name) VALUES(?,'HERB',?)",revision,name);
            db.update("UPDATE content_resources SET published_revision_id=?,visibility_status='PUBLISHED' WHERE id=?",revision,resource);
            db.update("INSERT INTO revision_evidence(revision_id,document_id,location_label,quote_text,parse_run_id,reading_edition_id,locator,quote_hash) SELECT ?,document_id,location_label,quote_text,parse_run_id,reading_edition_id,locator,quote_hash FROM revision_evidence WHERE id=81009",revision);
            if(i<3)db.update("INSERT INTO formula_ingredients(formula_resource_id,formula_revision_id,herb_resource_id,herb_revision_id,evidence_id,sort_order) VALUES(?,?,?,?,81009,?)",RESOURCE,REVISION,resource,revision,i);
        }
        db.update("INSERT INTO knowledge_revision_aliases(revision_id,alias) VALUES(83001,'甲别名'),(83001,'同名'),(83002,'同名')");
    }
    @Test void aliasesDuplicatesAndDoseDoNotChangeSetScore(){
        String input="甲别名 10 克，甲草3g、丙草";
        var parsed=formulas.parse(OWNER,input);
        assertThat(parsed.items()).extracting(FormulaRecognition.Token::dose).containsExactly("10克","3g",null);
        var result=formulas.match(OWNER,input,parsed.fingerprint(),List.of("83001","83001","83003"));
        assertThat(result.candidates()).hasSize(1);
        var first=result.candidates().get(0);
        assertThat(first.score()).isEqualTo(1.0/3);
        assertThat(first.matched().get(0).evidence().quoteText()).isEqualTo("合成测试");
        assertThat(first.missing().get(0).herb().name()).isEqualTo("乙草");
        assertThat(first.extra().get(0).name()).isEqualTo("丙草");
    }
    @Test void ambiguousMustChooseAndUnknownCannotBeSilentlyDiscarded(){
        assertThat(formulas.parse(OWNER,"甲草１０．５克；乙草三钱").items())
            .extracting(FormulaRecognition.Token::dose).containsExactly("１０．５克","三钱");
        var parsed=formulas.parse(OWNER,"同名 乙草");
        assertThat(parsed.items().get(0).state()).isEqualTo("AMBIGUOUS");
        assertThatThrownBy(()->formulas.match(OWNER,"同名 乙草",parsed.fingerprint(),List.of("83003","83002"))).isInstanceOf(ApiException.class);
        assertThat(formulas.match(OWNER,"同名 乙草",parsed.fingerprint(),List.of("83001","83002")).candidates().get(0).score()).isOne();
        var unknown=formulas.parse(OWNER,"甲草,未知");
        assertThat(unknown.items().get(1).state()).isEqualTo("UNKNOWN");
        assertThatThrownBy(()->formulas.match(OWNER,"甲草,未知",unknown.fingerprint(),List.of("83001","83002"))).isInstanceOf(ApiException.class);
    }
    @Test void emptyAndOutOfScopeReturnNoFabricatedEvidence(){
        assertThatThrownBy(()->formulas.parse(OWNER,"，；")).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->formulas.parse(OWNER,"甲草 ".repeat(101))).isInstanceOf(ApiException.class);
        var parsed=formulas.parse(OWNER,"丙草");
        assertThat(formulas.match(OWNER,"丙草",parsed.fingerprint(),List.of("83003")).candidates()).isEmpty();
        assertThat(retrieval.retrieve(OWNER,"不存在",5).candidates()).isEmpty();
        var found=retrieval.retrieve(OWNER,"固定别名",5);
        assertThat(found.unavailable()).containsExactly("VECTOR","GRAPH");
        assertThat(found.candidates().get(0).signals().get(0).metricName()).isEqualTo("alias");
    }
    @Test void staleInputAndHiddenIngredientInvalidateWholeFormula(){
        var parsed=formulas.parse(OWNER,"甲草");
        db.update("UPDATE content_resources SET visibility_status='SUSPENDED' WHERE id=82002");
        assertThat(formulas.match(OWNER,"甲草",parsed.fingerprint(),List.of("83001")).candidates()).isEmpty();
        db.update("UPDATE source_documents SET rag_use_allowed=0 WHERE id=?",DOCUMENT);
        assertThatThrownBy(()->formulas.match(OWNER,"甲草",parsed.fingerprint(),List.of("83001"))).isInstanceOf(ApiException.class);
        assertThat(retrieval.retrieve(OWNER,"甲草",5).candidates()).isEmpty();
    }
    @Test void permissionAndBounds(){
        assertThatThrownBy(()->formulas.parse(999998,"甲草")).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->retrieval.retrieve(999998,"甲草",1)).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->retrieval.retrieve(OWNER," ",1)).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->retrieval.retrieve(OWNER,"甲草",51)).isInstanceOf(ApiException.class);
    }
    private JsonNode call(String path,String token,Object body,int code)throws Exception{
        var request=post("/api/v1/"+path).contentType("application/json").content(json.writeValueAsBytes(body));
        if(token!=null)request.header("Authorization","Bearer "+token);
        return json.readTree(mvc.perform(request).andExpect(status().is(code)).andReturn().getResponse().getContentAsByteArray()).path("data");
    }
    @Test void authenticatedConfirmationIsRepeatable()throws Exception{
        String base="qa/formulas/";
        var body=Map.of("text","甲草");
        call(base+"parse",null,body,401);
        db.update("UPDATE sys_users SET password_hash=? WHERE id=?",passwords.encode("TestPass891!"),OWNER);
        String token=call("auth/login",null,Map.of("username","q1_fixture","password","TestPass891!"),200).path("accessToken").asText();
        String hash=call(base+"parse",token,body,200).path("fingerprint").asText();
        var request=Map.of("text","甲草","fingerprint",hash,"revisionIds",List.of("83001"));
        var result=call(base+"match",token,request,200);
        assertThat(call(base+"match",token,request,200)).isEqualTo(result);
        call(base+"match",token,Map.of("text","甲草","fingerprint",hash,"revisionIds",List.of(83001)),400);
        call(base+"match",token,Map.of("text","乙草","fingerprint",hash,"revisionIds",List.of("83001")),409);
    }
}
