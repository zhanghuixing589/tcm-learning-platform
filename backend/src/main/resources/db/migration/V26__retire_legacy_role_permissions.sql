-- Close legacy templates everywhere; account mappings are an explicit local P6 command.
-- Keep role/permission dictionaries and all user assignments, content and history intact.
INSERT INTO sys_permissions(code,name) VALUES('community:article:history','查看旧文章审核历史');
INSERT INTO sys_role_permissions(role_id,permission_id)
 SELECT r.id,p.id FROM sys_roles r JOIN sys_permissions p
 ON r.code='CONTENT_OPERATOR' AND p.code='community:article:history';

DELETE rp FROM sys_role_permissions rp JOIN sys_roles r ON r.id=rp.role_id
 WHERE r.code='REVIEWER';
DELETE rp FROM sys_role_permissions rp JOIN sys_permissions p ON p.id=rp.permission_id
 WHERE p.code IN ('contribution:submit','community:moderate');
