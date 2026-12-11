-- G4: independent circles. PURPOSE sections and legacy content retain their identities.
CREATE TABLE community_circle_policies (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, config JSON NOT NULL, reason VARCHAR(1000) NOT NULL,
 created_by BIGINT NULL, created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 CONSTRAINT fk_circle_policy_actor FOREIGN KEY(created_by) REFERENCES sys_users(id)
) ENGINE=InnoDB;
INSERT INTO community_circle_policies(config,reason) VALUES
(JSON_OBJECT('minAccountDays',7,'minPublicPosts',3,'observationDays',7,'extensionDays',7,'minMembers',5,'minEstablishedMembers',3,'minAuthors',3,'minPosts',5),'G4 confirmed initial policy');
CREATE TABLE community_circle_policy_head (
 id TINYINT PRIMARY KEY, policy_id BIGINT NOT NULL, lock_version INT NOT NULL DEFAULT 0,
 CONSTRAINT ck_circle_head_single CHECK(id=1),
 CONSTRAINT fk_circle_head_policy FOREIGN KEY(policy_id) REFERENCES community_circle_policies(id)
) ENGINE=InnoDB;
INSERT INTO community_circle_policy_head(id,policy_id) VALUES(1,1);
CREATE TABLE community_circles (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, name VARCHAR(64) NOT NULL, normalized_name VARCHAR(128) COLLATE utf8mb4_0900_as_cs NOT NULL,
 description VARCHAR(500) NOT NULL, rules_text VARCHAR(4000) NOT NULL, theme VARCHAR(1000) NOT NULL,
 creator_id BIGINT NOT NULL, owner_id BIGINT NULL, policy_id BIGINT NOT NULL,
 lifecycle VARCHAR(16) NOT NULL DEFAULT 'OBSERVING', management_status VARCHAR(16) NOT NULL DEFAULT 'MANAGED',
 observation_started_at DATETIME(3) NOT NULL, deadline DATETIME(3) NULL, paused_seconds BIGINT NULL,
 extension_count INT NOT NULL DEFAULT 0, lock_version INT NOT NULL DEFAULT 0,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 UNIQUE KEY uq_circle_name(normalized_name), KEY ix_circle_due(lifecycle,management_status,deadline), KEY ix_circle_owner(owner_id,lifecycle),
 CONSTRAINT fk_circle_creator FOREIGN KEY(creator_id) REFERENCES sys_users(id),
 CONSTRAINT fk_circle_owner FOREIGN KEY(owner_id) REFERENCES sys_users(id),
 CONSTRAINT fk_circle_policy FOREIGN KEY(policy_id) REFERENCES community_circle_policies(id),
 CONSTRAINT ck_circle_lifecycle CHECK(lifecycle IN ('OBSERVING','FORMAL','ARCHIVED')),
 CONSTRAINT ck_circle_management CHECK(management_status IN ('MANAGED','UNMANAGED')),
 CONSTRAINT ck_circle_extension CHECK(extension_count BETWEEN 0 AND 1),
 CONSTRAINT ck_circle_owner_state CHECK((management_status='MANAGED' AND owner_id IS NOT NULL) OR (management_status='UNMANAGED' AND owner_id IS NULL)),
 CONSTRAINT ck_circle_pause CHECK(paused_seconds IS NULL OR paused_seconds>=0)
) ENGINE=InnoDB;
CREATE TABLE community_circle_members (
 circle_id BIGINT NOT NULL, user_id BIGINT NOT NULL, state VARCHAR(16) NOT NULL,
 joined_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), left_at DATETIME(3) NULL,
 PRIMARY KEY(circle_id,user_id), KEY ix_circle_member_user(user_id,state),
 CONSTRAINT fk_circle_member_circle FOREIGN KEY(circle_id) REFERENCES community_circles(id),
 CONSTRAINT fk_circle_member_user FOREIGN KEY(user_id) REFERENCES sys_users(id),
 CONSTRAINT ck_circle_member_state CHECK(state IN ('JOINED','LEFT','REMOVED'))
) ENGINE=InnoDB;
CREATE TABLE community_circle_applications (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, applicant_id BIGINT NOT NULL, circle_id BIGINT NULL,
 kind VARCHAR(16) NOT NULL, target_version INT NULL, payload JSON NOT NULL,
 eligibility_snapshot JSON NOT NULL, risk_snapshot JSON NOT NULL, review_class VARCHAR(24) NOT NULL,
 status VARCHAR(24) NOT NULL, reviewer_id BIGINT NULL, reason VARCHAR(2000) NULL,
 lock_version INT NOT NULL DEFAULT 0, created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), decided_at DATETIME(3) NULL,
 KEY ix_circle_applicant(applicant_id,id), KEY ix_circle_application_queue(status,id),
 CONSTRAINT fk_circle_application_user FOREIGN KEY(applicant_id) REFERENCES sys_users(id),
 CONSTRAINT fk_circle_application_circle FOREIGN KEY(circle_id) REFERENCES community_circles(id),
 CONSTRAINT fk_circle_application_reviewer FOREIGN KEY(reviewer_id) REFERENCES sys_users(id),
 CONSTRAINT ck_circle_application_kind CHECK(kind IN ('CREATE','PROFILE')),
 CONSTRAINT ck_circle_application_status CHECK(status IN ('PENDING','WAITING_PROFESSIONAL','APPROVED','REJECTED','WITHDRAWN')),
 CONSTRAINT ck_circle_application_review CHECK(review_class IN ('ORDINARY','PROFESSIONAL','HIGH_SENSITIVITY'))
) ENGINE=InnoDB;
CREATE TABLE community_circle_evaluations (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, circle_id BIGINT NOT NULL, policy_id BIGINT NOT NULL,
 cutoff_at DATETIME(3) NOT NULL, expected_deadline DATETIME(3) NOT NULL,
 snapshot JSON NOT NULL, outcome VARCHAR(24) NOT NULL, fingerprint CHAR(64) NOT NULL,
 UNIQUE KEY uq_circle_evaluation(circle_id,expected_deadline,fingerprint),
 CONSTRAINT fk_circle_eval_circle FOREIGN KEY(circle_id) REFERENCES community_circles(id),
 CONSTRAINT fk_circle_eval_policy FOREIGN KEY(policy_id) REFERENCES community_circle_policies(id),
 CONSTRAINT ck_circle_eval_outcome CHECK(outcome IN ('REPORT_DEFERRED','FORMAL','EXTENDED','ARCHIVED'))
) ENGINE=InnoDB;
CREATE TABLE community_circle_events (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, circle_id BIGINT NULL, application_id BIGINT NULL, actor_id BIGINT NULL,
 event_type VARCHAR(48) NOT NULL, event_key VARCHAR(191) NOT NULL, payload JSON NOT NULL,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), UNIQUE KEY uq_circle_event(event_key),
 CONSTRAINT fk_circle_event_circle FOREIGN KEY(circle_id) REFERENCES community_circles(id),
 CONSTRAINT fk_circle_event_application FOREIGN KEY(application_id) REFERENCES community_circle_applications(id),
 CONSTRAINT fk_circle_event_actor FOREIGN KEY(actor_id) REFERENCES sys_users(id)
) ENGINE=InnoDB;
ALTER TABLE community_post_profiles ADD COLUMN circle_id BIGINT NULL,
 ADD COLUMN circle_pinned BOOLEAN NOT NULL DEFAULT FALSE,
 ADD COLUMN circle_pin_version INT NOT NULL DEFAULT 0,
 ADD KEY ix_post_circle(circle_id,resource_id),
 ADD CONSTRAINT fk_post_circle FOREIGN KEY(circle_id) REFERENCES community_circles(id);
