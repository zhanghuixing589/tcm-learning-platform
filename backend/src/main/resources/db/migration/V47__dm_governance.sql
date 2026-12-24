-- V38 already defines the five independent permissions.
CREATE TABLE dm_governance_cases (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 reporter_id BIGINT NOT NULL, subject_id BIGINT NOT NULL, conversation_id BIGINT NOT NULL,
 reason_code VARCHAR(32) NOT NULL, risk_level VARCHAR(10) NOT NULL DEFAULT 'NORMAL',
 status VARCHAR(24) NOT NULL DEFAULT 'NEW', assignee_id BIGINT, duplicate_id BIGINT,
 lock_version BIGINT NOT NULL DEFAULT 0, current_decision_id BIGINT, proposed_id BIGINT,
 appeal_rounds INT NOT NULL DEFAULT 0 CHECK(appeal_rounds BETWEEN 0 AND 2),
 chain_closed BOOLEAN NOT NULL DEFAULT FALSE, due_at DATETIME(3), closed_at DATETIME(3),
 created_at DATETIME(3) NOT NULL, public_result VARCHAR(500), erased_at DATETIME(3),
 CHECK(reporter_id<>subject_id),
 FOREIGN KEY(reporter_id) REFERENCES sys_users(id), FOREIGN KEY(subject_id) REFERENCES sys_users(id),
 FOREIGN KEY(assignee_id) REFERENCES sys_users(id), FOREIGN KEY(conversation_id) REFERENCES dm_conversations(id),
 FOREIGN KEY(duplicate_id) REFERENCES dm_governance_cases(id),
 INDEX(status,due_at),INDEX(assignee_id,status),INDEX(subject_id,id),INDEX(reporter_id,id),INDEX(closed_at)
);
CREATE TABLE dm_case_events (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, case_id BIGINT NOT NULL, actor_id BIGINT,
 action VARCHAR(32) NOT NULL, previous_state VARCHAR(24), next_state VARCHAR(24) NOT NULL,
 request_key VARBINARY(128) NOT NULL, request_hash BINARY(32) NOT NULL,
 result_version BIGINT NOT NULL, occurred_at DATETIME(3) NOT NULL,
 FOREIGN KEY(case_id) REFERENCES dm_governance_cases(id),
 FOREIGN KEY(actor_id) REFERENCES sys_users(id), UNIQUE(actor_id,request_key), INDEX(case_id,id)
);
CREATE TABLE dm_evidence_snapshots (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, case_id BIGINT NOT NULL, submitter_id BIGINT NOT NULL,
 source_message_id BIGINT, sender_id BIGINT, sent_at DATETIME(3), captured_at DATETIME(3) NOT NULL,
 payload TEXT, media_type VARCHAR(64), image_bytes MEDIUMBLOB, digest BINARY(32) NOT NULL,
 FOREIGN KEY(case_id) REFERENCES dm_governance_cases(id), FOREIGN KEY(submitter_id) REFERENCES sys_users(id),
 INDEX(case_id,id),INDEX(source_message_id)
);
CREATE TABLE dm_evidence_access (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, actor_id BIGINT NOT NULL, case_id BIGINT NOT NULL,
 evidence_id BIGINT NOT NULL, allowed BOOLEAN NOT NULL, accessed_at DATETIME(3) NOT NULL,
 INDEX(case_id,id), INDEX(accessed_at)
);
CREATE TABLE dm_decisions (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, case_id BIGINT NOT NULL, handler_id BIGINT NOT NULL,
 outcome VARCHAR(24) NOT NULL, public_summary VARCHAR(500) NOT NULL, internal_reason VARCHAR(1000) NOT NULL,
 basis VARCHAR(300) NOT NULL, policy_version VARCHAR(64) NOT NULL, prior_id BIGINT,
 severity INT NOT NULL CHECK(severity BETWEEN 0 AND 6), days_count INT,
 decided_at DATETIME(3) NOT NULL, notification_id BIGINT, deadline DATETIME(3),
 FOREIGN KEY(case_id) REFERENCES dm_governance_cases(id), FOREIGN KEY(handler_id) REFERENCES sys_users(id),
 FOREIGN KEY(prior_id) REFERENCES dm_decisions(id), FOREIGN KEY(notification_id) REFERENCES user_notifications(id),
 UNIQUE(case_id,id)
);
ALTER TABLE dm_governance_cases
 ADD FOREIGN KEY(id,current_decision_id) REFERENCES dm_decisions(case_id,id),
 ADD FOREIGN KEY(id,proposed_id) REFERENCES dm_decisions(case_id,id);
CREATE TABLE dm_penalties (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, case_id BIGINT NOT NULL, decision_id BIGINT, user_id BIGINT NOT NULL,
 severity INT NOT NULL CHECK(severity BETWEEN 1 AND 6), starts_at DATETIME(3) NOT NULL,
 ends_at DATETIME(3), status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE', revoked_at DATETIME(3),
 CHECK(severity IN (1,6) OR ends_at IS NOT NULL),
 FOREIGN KEY(case_id) REFERENCES dm_governance_cases(id), FOREIGN KEY(user_id) REFERENCES sys_users(id),
 FOREIGN KEY(case_id,decision_id) REFERENCES dm_decisions(case_id,id), UNIQUE(decision_id),
 INDEX(user_id,status,ends_at), INDEX(status,ends_at)
);
CREATE TABLE dm_appeals (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, case_id BIGINT NOT NULL, decision_id BIGINT NOT NULL,
 round_no INT, status VARCHAR(20) NOT NULL, submitted_at DATETIME(3) NOT NULL,
 FOREIGN KEY(case_id,decision_id) REFERENCES dm_decisions(case_id,id),
 UNIQUE(case_id,round_no), UNIQUE(decision_id)
);
CREATE TABLE dm_case_reviews (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, case_id BIGINT NOT NULL, reviewer_id BIGINT NOT NULL,
 action VARCHAR(32) NOT NULL, reason VARCHAR(1000) NOT NULL, reviewed_at DATETIME(3) NOT NULL,
 FOREIGN KEY(case_id) REFERENCES dm_governance_cases(id), FOREIGN KEY(reviewer_id) REFERENCES sys_users(id),
 INDEX(case_id,reviewer_id)
);
INSERT INTO sys_role_permissions(role_id,permission_id)
 SELECT r.id,p.id FROM sys_roles r JOIN sys_permissions p ON p.code IN
 ('message:case:manage','message:evidence:read','message:appeal:review','message:penalty:review','message:audit:read')
 WHERE r.code='ADMIN';
