-- Add target responsibility templates; do not migrate user assignments.
INSERT INTO sys_roles(code,name,description) VALUES
 ('CONTENT_OPERATOR','内容运营者','科普资源运营审核、分类与显式发布'),
 ('PROFESSIONAL_REVIEWER','专业审核员','专业准入与复核；须另行核验有效范围'),
 ('COMMUNITY_MODERATOR','社区治理员','社区案件、申诉与圈子生命周期治理');

INSERT INTO sys_permissions(code,name) VALUES
 ('source:submit','提交知识来源'),
 ('knowledge:submit','提交知识草稿与修订'),
 ('science:submit','提交科普资源'),
 ('source:review','知识来源准入审核'),
 ('science:review','科普资源运营审核'),
 ('science:publish','科普资源发布与下架'),
 ('science:catalog:manage','科普资源分类维护'),
 ('science:professional:review','科普资源专业复核'),
 ('community:case:manage','社区案件处理'),
 ('community:appeal:review','社区申诉处理'),
 ('community:section:govern','圈子生命周期治理');

INSERT INTO sys_role_permissions(role_id,permission_id)
 SELECT r.id,p.id FROM sys_roles r JOIN sys_permissions p
 ON (r.code='CONTRIBUTOR' AND p.code IN ('source:submit','knowledge:submit','science:submit'))
 OR (r.code='CONTENT_OPERATOR' AND p.code IN ('science:review','science:publish','science:catalog:manage'))
 OR (r.code='PROFESSIONAL_REVIEWER' AND p.code IN ('source:review','science:professional:review'))
 OR (r.code='COMMUNITY_MODERATOR' AND p.code IN ('community:case:manage','community:appeal:review','community:section:govern'));

-- knowledge:review remains on legacy REVIEWER only until scope checks are
-- implemented in P2. Do not expose its existing broad routes to the new role.
-- Keep all legacy templates, accounts, review targets and audit history intact.
