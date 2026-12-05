-- Separate public circle maintenance from the controlled legacy ARTICLE reviewer.
-- Preserve existing REVIEWER pin abilities; do not migrate any user or circle owner.
INSERT INTO sys_permissions(code,name) VALUES('community:post:pin','社区帖子置顶维护');

INSERT INTO sys_role_permissions(role_id,permission_id)
SELECT r.id,p.id FROM sys_roles r JOIN sys_permissions p ON p.code='community:post:pin'
WHERE r.code IN ('COMMUNITY_MODERATOR','REVIEWER');

-- community:moderate stays exclusively on its existing templates until ARTICLE
-- responsibility mapping is approved. Configuration and future governance gates
-- remain independent; no case/appeal/lifecycle endpoints are introduced here.
