package cn.tcm.platform.science.domain;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class ScienceRiskRulesTest {
    @Test void medicalSignalsOverrideCultureAndMissingSelectableText() {
        assertEquals("HIGH",ScienceRiskRules.classify("历史文献与儿童用药禁忌",List.of(),false));
        assertEquals("GENERAL",ScienceRiskRules.classify("古籍沿革中的经络理论",List.of(),true));
        assertEquals("GENERAL",ScienceRiskRules.classify("历史文献中的特定主题",List.of("特定主题"),false));
    }
    @Test void culturalExemptionRequiresReadableSuccessfulProductAndUnknownStaysConservative() {
        assertEquals("LOW",ScienceRiskRules.classify("历史与文化人物介绍",List.of(),true));
        assertEquals("UNKNOWN",ScienceRiskRules.classify("历史与文化人物介绍",List.of(),false));
        assertEquals("UNKNOWN",ScienceRiskRules.classify("无可判定内容",List.of(),true));
        assertTrue(ScienceRiskRules.medicalText("每次服用三克"));
    }
    @Test void rightsDeclarationStillRequiresBothSourcesAndScope() {
        assertFalse(ScienceRiskRules.declared(Map.of("licenseType","AUTHORIZED","copyrightSource","材料")));
        assertFalse(ScienceRiskRules.declared(Map.of("licenseType","UNKNOWN","copyrightSource","材料","authorizationScope","阅读")));
        assertTrue(ScienceRiskRules.declared(Map.of("licenseType","AUTHORIZED","copyrightSource","材料","authorizationScope","阅读")));
        assertEquals("science-risk-2026-12-02-v1",ScienceRiskRules.VERSION);
    }
}
