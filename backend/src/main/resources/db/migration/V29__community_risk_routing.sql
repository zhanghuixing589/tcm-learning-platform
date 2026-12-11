CREATE TABLE community_governance_policies (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 version_no INT NOT NULL,
 config JSON NOT NULL,
 reason VARCHAR(1000) NOT NULL,
 created_by BIGINT NULL,
 created_at DATETIME(3) NOT NULL DEFAULT (UTC_TIMESTAMP(3)),
 UNIQUE KEY uk_risk_policy_version(version_no),
 CONSTRAINT ck_risk_policy_version CHECK(version_no>0),
 CONSTRAINT fk_risk_policy_creator FOREIGN KEY(created_by) REFERENCES sys_users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE community_governance_policy_heads (
 id TINYINT NOT NULL PRIMARY KEY,
 policy_id BIGINT NOT NULL,
 lock_version INT NOT NULL DEFAULT 0,
 updated_by BIGINT NULL,
 updated_at DATETIME(3) NOT NULL DEFAULT (UTC_TIMESTAMP(3)),
 CONSTRAINT ck_risk_head_singleton CHECK(id=1),
 CONSTRAINT ck_risk_head_version CHECK(lock_version>=0),
 CONSTRAINT fk_risk_head_policy FOREIGN KEY(policy_id) REFERENCES community_governance_policies(id),
 CONSTRAINT fk_risk_head_actor FOREIGN KEY(updated_by) REFERENCES sys_users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT INTO community_governance_policies(version_no,config,reason)
 VALUES(1,JSON_OBJECT('schemaVersion',1,'rules',JSON_ARRAY()),'Initial empty literal policy; no professional verification implied');
INSERT INTO community_governance_policy_heads(id,policy_id) SELECT 1,id FROM community_governance_policies WHERE version_no=1;
INSERT INTO sys_permissions(code,name) VALUES('community:risk-policy:manage','社区风险政策管理');
INSERT INTO sys_role_permissions(role_id,permission_id)
 SELECT r.id,p.id FROM sys_roles r JOIN sys_permissions p ON r.code='ADMIN' AND p.code='community:risk-policy:manage';

CREATE TABLE community_risk_evaluations (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 policy_id BIGINT NOT NULL,
 policy_head_version INT NOT NULL,
 target_kind VARCHAR(16) NOT NULL,
 resource_id BIGINT NULL,
 resource_revision_id BIGINT NULL,
 comment_id BIGINT NULL,
 comment_revision_id BIGINT NULL,
 base_resource_revision_id BIGINT NULL,
 base_comment_revision_id BIGINT NULL,
 submitted_by BIGINT NOT NULL,
 generation INT NOT NULL DEFAULT 1,
 supersedes_id BIGINT NULL,
 active TINYINT NOT NULL DEFAULT 1,
 active_resource_revision BIGINT GENERATED ALWAYS AS (CASE WHEN active=1 THEN resource_revision_id ELSE NULL END) STORED,
 active_comment_revision BIGINT GENERATED ALWAYS AS (CASE WHEN active=1 THEN comment_revision_id ELSE NULL END) STORED,
 disposition VARCHAR(12) NOT NULL,
 review_class VARCHAR(24) NOT NULL,
 status VARCHAR(32) NOT NULL,
 content_sha256 CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 policy_snapshot JSON NOT NULL,
 result_snapshot JSON NOT NULL,
 case_id BIGINT NULL,
 lock_version INT NOT NULL DEFAULT 0,
 created_at DATETIME(3) NOT NULL DEFAULT (UTC_TIMESTAMP(3)),
 UNIQUE KEY uk_risk_eval_resource_generation(resource_revision_id,generation),
 UNIQUE KEY uk_risk_eval_comment_generation(comment_revision_id,generation),
 UNIQUE KEY uk_risk_eval_active_resource(active_resource_revision),
 UNIQUE KEY uk_risk_eval_active_comment(active_comment_revision),
 UNIQUE KEY uk_risk_eval_resource_binding(id,resource_id,resource_revision_id),
 UNIQUE KEY uk_risk_eval_comment_binding(id,comment_id,comment_revision_id),
 KEY ix_risk_eval_queue(status,id),
 KEY ix_risk_eval_author(submitted_by,id),
 CONSTRAINT ck_risk_eval_target CHECK(
  (target_kind IN ('POST','ARTICLE') AND resource_id IS NOT NULL AND resource_revision_id IS NOT NULL AND comment_id IS NULL AND comment_revision_id IS NULL AND base_comment_revision_id IS NULL)
  OR(target_kind='COMMENT' AND comment_id IS NOT NULL AND comment_revision_id IS NOT NULL AND resource_id IS NULL AND resource_revision_id IS NULL AND base_resource_revision_id IS NULL)),
 CONSTRAINT ck_risk_eval_result CHECK(disposition IN ('ALLOW','WARN','HOLD')),
 CONSTRAINT ck_risk_eval_class CHECK(review_class IN ('ORDINARY','PROFESSIONAL','HIGH_SENSITIVITY')),
 CONSTRAINT ck_risk_eval_state CHECK(status IN ('NO_ACTION','WARN_PENDING','HELD','WAITING_PROFESSIONAL','RELEASED','RETURNED','WITHDRAWN','LINKED_CASE','SUPERSEDED')),
 CONSTRAINT ck_risk_eval_version CHECK(generation>0 AND lock_version>=0 AND policy_head_version>=0 AND active IN (0,1)),
 CONSTRAINT fk_risk_eval_policy FOREIGN KEY(policy_id) REFERENCES community_governance_policies(id),
 CONSTRAINT fk_risk_eval_author FOREIGN KEY(submitted_by) REFERENCES sys_users(id),
 CONSTRAINT fk_risk_eval_resource FOREIGN KEY(resource_id,resource_revision_id) REFERENCES content_revisions(resource_id,id),
 CONSTRAINT fk_risk_eval_comment FOREIGN KEY(comment_id,comment_revision_id) REFERENCES community_comment_revisions(comment_id,id),
 CONSTRAINT fk_risk_eval_base_resource FOREIGN KEY(resource_id,base_resource_revision_id) REFERENCES content_revisions(resource_id,id),
 CONSTRAINT fk_risk_eval_base_comment FOREIGN KEY(comment_id,base_comment_revision_id) REFERENCES community_comment_revisions(comment_id,id),
 CONSTRAINT fk_risk_eval_previous_resource FOREIGN KEY(supersedes_id,resource_id,resource_revision_id) REFERENCES community_risk_evaluations(id,resource_id,resource_revision_id),
 CONSTRAINT fk_risk_eval_previous_comment FOREIGN KEY(supersedes_id,comment_id,comment_revision_id) REFERENCES community_risk_evaluations(id,comment_id,comment_revision_id),
 CONSTRAINT fk_risk_eval_resource_case FOREIGN KEY(case_id,resource_id,resource_revision_id) REFERENCES community_governance_cases(id,resource_id,resource_revision_id),
 CONSTRAINT fk_risk_eval_comment_case FOREIGN KEY(case_id,comment_id,comment_revision_id) REFERENCES community_governance_cases(id,comment_id,comment_revision_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE community_rule_hits (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 evaluation_id BIGINT NOT NULL,
 rule_key VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 rule_snapshot JSON NOT NULL,
 evidence_snapshot JSON NOT NULL,
 action VARCHAR(12) NOT NULL,
 excepted TINYINT NOT NULL,
 created_at DATETIME(3) NOT NULL DEFAULT (UTC_TIMESTAMP(3)),
 UNIQUE KEY uk_risk_hit_rule(evaluation_id,rule_key),
 CONSTRAINT ck_risk_hit_action CHECK(action IN ('WARN','HOLD') AND excepted IN (0,1)),
 CONSTRAINT fk_risk_hit_evaluation FOREIGN KEY(evaluation_id) REFERENCES community_risk_evaluations(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE community_risk_events (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 evaluation_id BIGINT NOT NULL,
 actor_id BIGINT NULL,
 event_type VARCHAR(48) NOT NULL,
 event_key VARCHAR(160) NULL,
 reason TEXT NULL,
 payload JSON NOT NULL,
 created_at DATETIME(3) NOT NULL DEFAULT (UTC_TIMESTAMP(3)),
 UNIQUE KEY uk_risk_event_key(evaluation_id,event_key),
 KEY ix_risk_event_history(evaluation_id,id),
 CONSTRAINT fk_risk_event_evaluation FOREIGN KEY(evaluation_id) REFERENCES community_risk_evaluations(id),
 CONSTRAINT fk_risk_event_actor FOREIGN KEY(actor_id) REFERENCES sys_users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
