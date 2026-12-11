CREATE TABLE community_governance_cases (
 id BIGINT NOT NULL AUTO_INCREMENT,
 resource_id BIGINT NULL,
 resource_revision_id BIGINT NULL,
 comment_id BIGINT NULL,
 comment_revision_id BIGINT NULL,
 status VARCHAR(32) NOT NULL DEFAULT 'OPEN',
 lock_version INT NOT NULL DEFAULT 0,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id),
 UNIQUE KEY uk_case_resource_version(resource_id,resource_revision_id),
 UNIQUE KEY uk_case_comment_version(comment_id,comment_revision_id),
 UNIQUE KEY uk_case_resource_binding(id,resource_id,resource_revision_id),
 UNIQUE KEY uk_case_comment_binding(id,comment_id,comment_revision_id),
 KEY ix_case_queue(status,id),
 CONSTRAINT ck_case_target CHECK (
  (resource_id IS NOT NULL AND resource_revision_id IS NOT NULL AND comment_id IS NULL AND comment_revision_id IS NULL)
  OR (comment_id IS NOT NULL AND comment_revision_id IS NOT NULL AND resource_id IS NULL AND resource_revision_id IS NULL)),
 CONSTRAINT ck_case_lock CHECK (lock_version>=0),
 CONSTRAINT fk_case_resource_version FOREIGN KEY(resource_id,resource_revision_id) REFERENCES content_revisions(resource_id,id),
 CONSTRAINT fk_case_comment_version FOREIGN KEY(comment_id,comment_revision_id) REFERENCES community_comment_revisions(comment_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

ALTER TABLE community_reports
 ADD resource_revision_id BIGINT NULL,
 ADD comment_revision_id BIGINT NULL,
 ADD case_id BIGINT NULL,
 ADD snapshot_status VARCHAR(24) NOT NULL DEFAULT 'LEGACY_UNBOUND',
 ADD lock_version INT NOT NULL DEFAULT 0,
 ADD UNIQUE KEY uk_report_case_binding(id,case_id),
 ADD KEY ix_report_case(case_id,id),
 ADD CONSTRAINT ck_report_binding CHECK (
  (snapshot_status='LEGACY_UNBOUND' AND case_id IS NULL AND resource_revision_id IS NULL AND comment_revision_id IS NULL)
  OR (snapshot_status='BOUND' AND case_id IS NOT NULL AND (
   (resource_id IS NOT NULL AND resource_revision_id IS NOT NULL AND comment_id IS NULL AND comment_revision_id IS NULL)
   OR (comment_id IS NOT NULL AND comment_revision_id IS NOT NULL AND resource_id IS NULL AND resource_revision_id IS NULL)))),
 ADD CONSTRAINT ck_report_lock CHECK(lock_version>=0),
 ADD CONSTRAINT fk_report_resource_case FOREIGN KEY(case_id,resource_id,resource_revision_id)
  REFERENCES community_governance_cases(id,resource_id,resource_revision_id),
 ADD CONSTRAINT fk_report_comment_case FOREIGN KEY(case_id,comment_id,comment_revision_id)
  REFERENCES community_governance_cases(id,comment_id,comment_revision_id);

CREATE TABLE community_report_events (
 id BIGINT NOT NULL AUTO_INCREMENT,
 case_id BIGINT NOT NULL,
 report_id BIGINT NOT NULL,
 actor_id BIGINT NOT NULL,
 event_type VARCHAR(40) NOT NULL,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id),
 UNIQUE KEY uk_report_event(report_id,event_type),
 KEY ix_report_event_case(case_id,id),
 KEY ix_report_event_binding(report_id,case_id),
 KEY ix_report_event_actor(actor_id),
 CONSTRAINT fk_report_event_binding FOREIGN KEY(report_id,case_id) REFERENCES community_reports(id,case_id),
 CONSTRAINT fk_report_event_actor FOREIGN KEY(actor_id) REFERENCES sys_users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
