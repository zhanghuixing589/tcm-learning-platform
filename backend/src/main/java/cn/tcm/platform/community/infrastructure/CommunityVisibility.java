package cn.tcm.platform.community.infrastructure;

/** Positive publication status is necessary but never cancels independent governance restrictions. */
public final class CommunityVisibility {
 private CommunityVisibility() {}
 public static String resourceAllowed(String resource,String revision){return "NOT EXISTS(SELECT 1 FROM community_content_restrictions restriction WHERE restriction.resource_id="+resource+".id AND restriction.active=1 AND (restriction.scope='RESOURCE' OR restriction.resource_revision_id="+revision+".id))";}
 public static String commentAllowed(String comment,String revision){return "NOT EXISTS(SELECT 1 FROM community_content_restrictions restriction WHERE restriction.comment_id="+comment+".id AND restriction.active=1 AND (restriction.scope='RESOURCE' OR restriction.comment_revision_id="+revision+".id))";}
}
