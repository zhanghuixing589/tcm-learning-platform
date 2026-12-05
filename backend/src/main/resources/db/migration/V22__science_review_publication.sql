-- P4 appends independent science targets; existing source/content/proposal keys are retained.
ALTER TABLE science_revisions
  ADD COLUMN metadata JSON NULL,
  DROP CHECK ck_science_professional,
  ADD CONSTRAINT ck_science_professional CHECK(professional_state IN ('UNDETERMINED','REQUIRED','IN_REVIEW','APPROVED','REJECTED','NOT_REQUIRED','NEEDS_EVIDENCE','DISPUTED')),
  ADD COLUMN content_fingerprint CHAR(64) NULL,
  ADD COLUMN review_basis_hash CHAR(64) NULL,
  ADD COLUMN system_risk_level VARCHAR(16) NOT NULL DEFAULT 'UNKNOWN',
  ADD COLUMN risk_level VARCHAR(16) NOT NULL DEFAULT 'UNKNOWN',
  ADD COLUMN risk_assessed_by BIGINT NULL,
  ADD COLUMN risk_basis TEXT NULL,
  ADD COLUMN exemption_reason TEXT NULL,
  ADD COLUMN risk_rule_version VARCHAR(80) NULL,
  ADD COLUMN required_domain_ids JSON NULL,
  ADD CONSTRAINT fk_science_risk_actor FOREIGN KEY(risk_assessed_by) REFERENCES sys_users(id),
  ADD CONSTRAINT ck_science_risk_level CHECK(risk_level IN ('LOW','GENERAL','HIGH','UNKNOWN') AND system_risk_level IN ('LOW','GENERAL','HIGH','UNKNOWN'));
ALTER TABLE science_resources
  ADD COLUMN catalog_kind VARCHAR(16) NOT NULL DEFAULT 'DOCUMENT',
  ADD COLUMN catalog_config JSON NULL,
  ADD COLUMN sort_order INT NOT NULL DEFAULT 0,
  ADD COLUMN featured BOOLEAN NOT NULL DEFAULT FALSE,
  ADD COLUMN current_takedown_event_id BIGINT NULL,
  ADD CONSTRAINT ck_science_catalog_kind CHECK(catalog_kind IN ('BOOK','DOCUMENT'));
ALTER TABLE science_resources ADD COLUMN rights_revoked_revision_id BIGINT NULL,
  ADD CONSTRAINT fk_science_revoked_rights FOREIGN KEY(id,rights_revoked_revision_id) REFERENCES science_revisions(resource_id,id);

CREATE TABLE science_publication_events (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  resource_id BIGINT NOT NULL,
  revision_id BIGINT NOT NULL,
  actor_id BIGINT NOT NULL,
  action VARCHAR(16) NOT NULL,
  command_key VARCHAR(120) NOT NULL,
  reason TEXT NOT NULL,
  basis TEXT NOT NULL,
  category VARCHAR(24) NOT NULL DEFAULT 'OPERATIONS',
  impact_scope JSON NOT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_science_publication_command(command_key),
  UNIQUE KEY uk_science_publication_owner(resource_id,id),
  CONSTRAINT fk_science_event_resource FOREIGN KEY(resource_id,revision_id) REFERENCES science_revisions(resource_id,id),
  CONSTRAINT fk_science_event_actor FOREIGN KEY(actor_id) REFERENCES sys_users(id),
  CONSTRAINT ck_science_event_action CHECK(action IN ('PUBLISH','TAKEDOWN','RESTORE')),
  CONSTRAINT ck_science_event_category CHECK(category IN ('OPERATIONS','MEDICAL','COPYRIGHT','FILE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
ALTER TABLE science_resources ADD CONSTRAINT fk_science_current_takedown FOREIGN KEY(id,current_takedown_event_id) REFERENCES science_publication_events(resource_id,id);
CREATE TABLE science_cases (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  resource_id BIGINT NOT NULL,
  revision_id BIGINT NOT NULL,
  case_type VARCHAR(24) NOT NULL,
  category VARCHAR(24) NOT NULL,
  takedown_event_id BIGINT NULL,
  original_task_id BIGINT NULL,
  requested_by BIGINT NOT NULL,
  reason TEXT NOT NULL,
  evidence JSON NOT NULL,
  evidence_hash CHAR(64) NOT NULL,
  required_domain_ids JSON NOT NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'OPEN',
  outcome VARCHAR(24) NULL,
  resolution TEXT NULL,
  lock_version INT NOT NULL DEFAULT 0,
  coordinated_by BIGINT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  resolved_at DATETIME(3) NULL,
  active_takedown_id BIGINT GENERATED ALWAYS AS (CASE WHEN case_type='TAKEDOWN' AND status IN ('OPEN','IN_REVIEW') THEN takedown_event_id ELSE NULL END) STORED,
  UNIQUE KEY uk_science_active_takedown_case(active_takedown_id),
  CONSTRAINT fk_science_case_revision FOREIGN KEY(resource_id,revision_id) REFERENCES science_revisions(resource_id,id),
  CONSTRAINT fk_science_case_event FOREIGN KEY(resource_id,takedown_event_id) REFERENCES science_publication_events(resource_id,id),
  CONSTRAINT fk_science_case_original FOREIGN KEY(original_task_id) REFERENCES review_tasks(id),
  CONSTRAINT fk_science_case_requester FOREIGN KEY(requested_by) REFERENCES sys_users(id),
  CONSTRAINT fk_science_case_coordinator FOREIGN KEY(coordinated_by) REFERENCES sys_users(id),
  CONSTRAINT ck_science_case_type CHECK(case_type IN ('DISPUTE','TAKEDOWN')),
  CONSTRAINT ck_science_case_status CHECK(status IN ('OPEN','IN_REVIEW','RESOLVED','WITHDRAWN')),
  CONSTRAINT ck_science_case_outcome CHECK(outcome IS NULL OR outcome IN ('APPROVED','REJECTED','UPHOLD','RESTORE_ALLOWED','REVISE_REQUIRED')),
  CONSTRAINT ck_science_case_target CHECK((case_type='TAKEDOWN' AND takedown_event_id IS NOT NULL) OR (case_type='DISPUTE' AND original_task_id IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
ALTER TABLE review_tasks
  DROP CHECK ck_review_target_one,
  ADD COLUMN science_revision_id BIGINT NULL,
  ADD COLUMN science_review_type VARCHAR(24) NULL,
  ADD COLUMN science_case_id BIGINT NULL,
  ADD COLUMN science_round INT NOT NULL DEFAULT 0,
  ADD COLUMN science_basis_hash CHAR(64) NULL,
  ADD UNIQUE KEY uk_science_review_round(science_revision_id,science_review_type,science_round),
  ADD CONSTRAINT fk_review_science_revision FOREIGN KEY(science_revision_id) REFERENCES science_revisions(id),
  ADD CONSTRAINT fk_review_science_case FOREIGN KEY(science_case_id) REFERENCES science_cases(id),
  ADD CONSTRAINT ck_review_target_one CHECK((revision_id IS NOT NULL)+(document_id IS NOT NULL)+(proposal_id IS NOT NULL)+(science_revision_id IS NOT NULL)=1),
  ADD CONSTRAINT ck_review_science_purpose CHECK(
    (science_revision_id IS NULL AND science_review_type IS NULL AND science_case_id IS NULL)
    OR (science_revision_id IS NOT NULL AND science_review_type IN ('OPERATIONS','PROFESSIONAL','DISPUTE','TAKEDOWN','TAKEDOWN_MEDICAL') AND science_round>=0)),
  ADD CONSTRAINT ck_review_science_case CHECK(science_review_type IS NULL OR science_review_type NOT IN ('DISPUTE','TAKEDOWN','TAKEDOWN_MEDICAL') OR science_case_id IS NOT NULL);
CREATE TABLE science_professional_opinions (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  revision_id BIGINT NOT NULL,
  review_task_id BIGINT NOT NULL,
  domain_id BIGINT NOT NULL,
  reviewer_id BIGINT NOT NULL,
  outcome VARCHAR(24) NOT NULL,
  note TEXT NOT NULL,
  evidence JSON NOT NULL,
  basis_hash CHAR(64) NOT NULL,
  rule_version VARCHAR(80) NOT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_science_task_domain(review_task_id,domain_id),
  CONSTRAINT fk_science_opinion_revision FOREIGN KEY(revision_id) REFERENCES science_revisions(id),
  CONSTRAINT fk_science_opinion_task FOREIGN KEY(review_task_id) REFERENCES review_tasks(id),
  CONSTRAINT fk_science_opinion_domain FOREIGN KEY(domain_id) REFERENCES professional_domains(id),
  CONSTRAINT fk_science_opinion_reviewer FOREIGN KEY(reviewer_id) REFERENCES sys_users(id),
  CONSTRAINT ck_science_opinion_outcome CHECK(outcome IN ('APPROVED','ERROR','INSUFFICIENT','CONFLICT'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
ALTER TABLE user_notifications
  ADD COLUMN science_resource_id BIGINT NULL,
  ADD CONSTRAINT fk_notification_science FOREIGN KEY(science_resource_id) REFERENCES science_resources(id),
  ADD CONSTRAINT ck_notification_business_target CHECK(resource_id IS NULL OR science_resource_id IS NULL);
ALTER TABLE file_risk_impacts
  ADD COLUMN science_event_id BIGINT NULL,
  ADD COLUMN basis TEXT NULL,
  ADD COLUMN impact_scope JSON NULL,
  ADD CONSTRAINT fk_file_risk_science_event FOREIGN KEY(science_event_id) REFERENCES science_publication_events(id);
-- Activate only the scoped science operation, never a wildcard medical authorization.
INSERT INTO sys_role_permissions(role_id,permission_id)
SELECT r.id,p.id FROM sys_roles r JOIN sys_permissions p ON p.code='science:professional:review'
WHERE r.code='PROFESSIONAL_REVIEWER' ON DUPLICATE KEY UPDATE role_id=role_id;
