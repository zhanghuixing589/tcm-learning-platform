CREATE TABLE professional_domains (
 id BIGINT PRIMARY KEY AUTO_INCREMENT,
 code VARCHAR(64) NOT NULL UNIQUE,
 name VARCHAR(100) NOT NULL UNIQUE,
 keywords JSON NOT NULL,
 active BOOLEAN NOT NULL DEFAULT TRUE,
 lock_version INT NOT NULL DEFAULT 0
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE professional_authorizations (
 id BIGINT PRIMARY KEY AUTO_INCREMENT,
 user_id BIGINT NOT NULL,
 domain_id BIGINT NOT NULL,
 operation VARCHAR(32) NOT NULL,
 starts_at DATETIME(3) NOT NULL,
 expires_at DATETIME(3) NOT NULL,
 status VARCHAR(16) NOT NULL,
 evidence VARCHAR(4000) NOT NULL,
 verified_by BIGINT NOT NULL,
 reason VARCHAR(1000) NOT NULL DEFAULT '',
 lock_version INT NOT NULL DEFAULT 0,
 UNIQUE KEY uq_professional_scope(user_id,domain_id,operation),
 FOREIGN KEY(user_id) REFERENCES sys_users(id),
 FOREIGN KEY(domain_id) REFERENCES professional_domains(id),
 FOREIGN KEY(verified_by) REFERENCES sys_users(id),
 CHECK(operation IN ('SOURCE_ADMISSION','KNOWLEDGE_REVIEW','SCIENCE_REVIEW')),
 CHECK(status IN ('ACTIVE','SUSPENDED','REVOKED')),
 CHECK(starts_at < expires_at),
 CHECK(user_id <> verified_by)
) ENGINE=InnoDB;

ALTER TABLE review_tasks
 ADD COLUMN professional_state VARCHAR(16) NOT NULL DEFAULT 'NOT_REQUIRED',
 ADD COLUMN system_domain_ids JSON NULL,
 ADD COLUMN supplement_domain_ids JSON NULL,
 ADD COLUMN required_domain_ids JSON NULL,
 ADD COLUMN professional_confirmed_by BIGINT NULL,
 ADD COLUMN professional_note VARCHAR(1000) NULL,
 ADD COLUMN authorization_snapshot JSON NULL,
 ADD CONSTRAINT fk_review_professional_confirmer FOREIGN KEY(professional_confirmed_by) REFERENCES sys_users(id),
 ADD CONSTRAINT ck_review_professional_state CHECK(professional_state IN ('NOT_REQUIRED','PENDING','CONFIRMED'));

-- Historical decisions are not reclassified or assigned invented authorization evidence.
UPDATE review_tasks t LEFT JOIN content_revisions v ON v.id=t.revision_id
 LEFT JOIN content_resources r ON r.id=v.resource_id
 SET t.professional_state='PENDING',t.system_domain_ids=JSON_ARRAY(),t.supplement_domain_ids=JSON_ARRAY()
 WHERE t.status='PENDING' AND (t.document_id IS NOT NULL OR t.proposal_id IS NOT NULL OR r.resource_type='KNOWLEDGE');

INSERT INTO sys_role_permissions(role_id,permission_id)
 SELECT r.id,p.id FROM sys_roles r JOIN sys_permissions p
 ON r.code='PROFESSIONAL_REVIEWER' AND p.code='knowledge:review';
