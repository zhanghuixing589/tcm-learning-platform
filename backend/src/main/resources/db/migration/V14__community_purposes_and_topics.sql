-- Add a separate purpose catalog without reclassifying existing sections/resources.
ALTER TABLE community_sections
 ADD COLUMN section_kind VARCHAR(16) NOT NULL DEFAULT 'LEGACY',
 ADD CONSTRAINT ck_section_kind CHECK(section_kind IN ('LEGACY','PURPOSE')),
 ADD KEY ix_section_kind(section_kind,sort_order,id);

INSERT INTO community_sections(code,name,normalized_name,description,sort_order,section_kind) VALUES
 ('purpose-discussion','知识讨论','知识讨论','交流中医药知识、理论观点及知识疑问。',10,'PURPOSE'),
 ('purpose-insights','学习心得','学习心得','分享学习笔记、阅读感悟及学习经验。',20,'PURPOSE'),
 ('purpose-resources','资源分享','资源分享','推荐书籍、视频、文献或其他学习资料。',30,'PURPOSE'),
 ('purpose-help','学习求助','学习求助','交流学习过程中遇到的问题、概念疑惑与学习方法。',40,'PURPOSE'),
 ('purpose-culture','文化随谈','文化随谈','交流中医历史、传统文化、医家故事及相关见闻。',50,'PURPOSE');

CREATE TABLE community_topics (
 id BIGINT NOT NULL AUTO_INCREMENT,
 name VARCHAR(64) NOT NULL,
 normalized_name VARCHAR(64) COLLATE utf8mb4_0900_bin NOT NULL,
 kind VARCHAR(16) NOT NULL,
 description VARCHAR(2000) NOT NULL DEFAULT '',
 active TINYINT NOT NULL DEFAULT 1,
 sort_order INT NOT NULL DEFAULT 0,
 lock_version INT NOT NULL DEFAULT 0,
 created_by BIGINT NOT NULL,
 updated_by BIGINT NOT NULL,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id),
 UNIQUE KEY uk_community_topic_name(normalized_name),
 KEY ix_community_topic_list(active,kind,sort_order,id),
 CONSTRAINT ck_community_topic_kind CHECK(kind IN ('SUBJECT','OBJECT')),
 CONSTRAINT ck_community_topic_active CHECK(active IN (0,1)),
 CONSTRAINT ck_community_topic_version CHECK(lock_version>=0),
 CONSTRAINT ck_community_topic_sort CHECK(sort_order BETWEEN 0 AND 100000),
 CONSTRAINT fk_community_topic_creator FOREIGN KEY(created_by) REFERENCES sys_users(id),
 CONSTRAINT fk_community_topic_updater FOREIGN KEY(updated_by) REFERENCES sys_users(id)
);

INSERT INTO sys_permissions(code,name) VALUES('community:topic:manage','管理社区话题');
INSERT INTO sys_role_permissions(role_id,permission_id)
 SELECT r.id,p.id FROM sys_roles r JOIN sys_permissions p ON p.code='community:topic:manage' WHERE r.code='ADMIN';
