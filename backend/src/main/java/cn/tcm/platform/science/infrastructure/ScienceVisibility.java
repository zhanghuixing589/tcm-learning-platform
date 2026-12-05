package cn.tcm.platform.science.infrastructure;

public final class ScienceVisibility {
    private ScienceVisibility() {}
    public static String publicSql(String r,String v){return "("+r+".rights_revoked_revision_id IS NULL OR "+r+".rights_revoked_revision_id<>"+v+".id) AND "+r+".publication_state='PUBLISHED' AND "+r+".published_revision_id="+v+".id AND "+v+".review_state='APPROVED' AND "+v+".risk_level IN ('LOW','GENERAL','HIGH') AND (("+v+".professional_state='NOT_REQUIRED' AND "+v+".risk_level='LOW' AND "+v+".risk_assessed_by IS NOT NULL AND "+v+".exemption_reason IS NOT NULL AND "+v+".risk_rule_version IS NOT NULL) OR "+v+".professional_state='APPROVED') AND NOT EXISTS(SELECT 1 FROM science_cases pc WHERE pc.revision_id="+v+".id AND pc.status IN ('OPEN','IN_REVIEW')) AND NOT EXISTS(SELECT 1 FROM file_risk_impacts fi WHERE fi.science_revision_id="+v+".id) AND EXISTS(SELECT 1 FROM sys_users su WHERE su.id="+r+".submitted_by AND su.status='ACTIVE')";}
}
