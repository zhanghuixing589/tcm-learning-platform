-- Q1 execution/transport ledgers only. Preserve old rows, no active generation or inferred snapshots.
ALTER TABLE async_jobs ADD COLUMN state_version BIGINT NOT NULL DEFAULT 0,
 ADD CONSTRAINT ck_index_job_version CHECK(state_version>=0);
ALTER TABLE async_job_attempts ADD COLUMN dispatch_version BIGINT NULL,
 ADD COLUMN stream_message_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
 ADD COLUMN consumer_name VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
 ADD CONSTRAINT ck_index_attempt_dispatch CHECK(dispatch_version IS NULL OR dispatch_version>=1);
ALTER TABLE rag_index_generations DROP INDEX uk_rag_config,
 ADD KEY ix_rag_config(config_hash),
 ADD COLUMN build_epoch BIGINT NOT NULL DEFAULT 1,
 ADD COLUMN catalog_version BIGINT NOT NULL DEFAULT 0,
 ADD COLUMN member_count INT NOT NULL DEFAULT 0,
 ADD COLUMN last_error VARCHAR(80) NULL,
 ADD CONSTRAINT ck_rag_generation_check CHECK(build_epoch>=1 AND catalog_version>=0 AND member_count>=0);
ALTER TABLE rag_index_head ADD COLUMN catalog_version BIGINT NOT NULL DEFAULT 0,
 ADD CONSTRAINT ck_rag_catalog_version CHECK(catalog_version>=0);

CREATE TABLE rag_index_targets (
 id BIGINT NOT NULL AUTO_INCREMENT,
 generation_id BIGINT NOT NULL, resource_id BIGINT NOT NULL, revision_id BIGINT NOT NULL,
 target_epoch BIGINT NOT NULL DEFAULT 1,
 desired_snapshot_id BIGINT NULL, vector_artifact_id BIGINT NULL, graph_artifact_id BIGINT NULL,
 state VARCHAR(16) NOT NULL DEFAULT 'DIRTY', last_error VARCHAR(80) NULL,
 lock_version BIGINT NOT NULL DEFAULT 0,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_rag_target(generation_id,resource_id),
 CONSTRAINT fk_rag_target_generation FOREIGN KEY(generation_id) REFERENCES rag_index_generations(id),
 CONSTRAINT fk_rag_target_resource FOREIGN KEY(resource_id) REFERENCES content_resources(id),
 CONSTRAINT fk_rag_target_revision FOREIGN KEY(revision_id) REFERENCES content_revisions(id),
 CONSTRAINT fk_rag_target_vector FOREIGN KEY(vector_artifact_id) REFERENCES rag_index_artifacts(id),
 CONSTRAINT fk_rag_target_graph FOREIGN KEY(graph_artifact_id) REFERENCES rag_index_artifacts(id),
 CONSTRAINT ck_rag_target_epoch CHECK(target_epoch>=1 AND lock_version>=0),
 CONSTRAINT ck_rag_target_state CHECK(state IN ('DIRTY','BUILDING','READY','EXCLUDED')),
 CONSTRAINT ck_rag_target_ready CHECK(state<>'READY' OR (desired_snapshot_id IS NOT NULL AND vector_artifact_id IS NOT NULL AND graph_artifact_id IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE rag_index_snapshots (
 id BIGINT NOT NULL AUTO_INCREMENT, target_id BIGINT NOT NULL, target_epoch BIGINT NOT NULL,
 content_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 fact_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 manifest JSON NOT NULL, expected_vector_count INT NOT NULL, expected_graph_count INT NOT NULL,
 graph_counts JSON NOT NULL, created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_rag_snapshot_epoch(target_id,target_epoch),
 CONSTRAINT fk_rag_snapshot_target FOREIGN KEY(target_id) REFERENCES rag_index_targets(id),
 CONSTRAINT ck_rag_snapshot_values CHECK(target_epoch>=1 AND expected_vector_count>=0 AND expected_graph_count>=0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
ALTER TABLE rag_index_targets ADD CONSTRAINT fk_rag_target_snapshot FOREIGN KEY(desired_snapshot_id) REFERENCES rag_index_snapshots(id);
ALTER TABLE rag_index_artifacts ADD COLUMN snapshot_id BIGINT NULL,
 ADD COLUMN fact_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
 ADD COLUMN expected_counts JSON NULL, ADD COLUMN actual_counts JSON NULL,
 ADD CONSTRAINT fk_rag_artifact_snapshot FOREIGN KEY(snapshot_id) REFERENCES rag_index_snapshots(id);

CREATE TABLE rag_index_dependencies (
 id BIGINT NOT NULL AUTO_INCREMENT, snapshot_id BIGINT NOT NULL,
 kind VARCHAR(16) NOT NULL, object_id BIGINT NOT NULL, fixed_revision_id BIGINT NULL,
 revision_key BIGINT GENERATED ALWAYS AS (COALESCE(fixed_revision_id,0)) STORED,
 observed_state JSON NOT NULL,
 PRIMARY KEY(id), UNIQUE KEY uk_rag_dependency(snapshot_id,kind,object_id,revision_key),
 KEY ix_rag_dependency_reverse(kind,object_id),
 CONSTRAINT fk_rag_dependency_snapshot FOREIGN KEY(snapshot_id) REFERENCES rag_index_snapshots(id),
 CONSTRAINT fk_rag_dependency_revision FOREIGN KEY(fixed_revision_id) REFERENCES content_revisions(id),
 CONSTRAINT ck_rag_dependency_kind CHECK(kind IN ('RESOURCE','OWNER','DOCUMENT')),
 CONSTRAINT ck_rag_dependency_identity CHECK(object_id>0 AND (fixed_revision_id IS NULL OR fixed_revision_id>0))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE rag_index_batches (
 id BIGINT NOT NULL AUTO_INCREMENT, artifact_id BIGINT NOT NULL,
 batch_no INT NOT NULL, batch_count INT NOT NULL, batch_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 state VARCHAR(16) NOT NULL DEFAULT 'PENDING', actual_count INT NULL,
 result_digest CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
 updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_rag_batch(artifact_id,batch_no),
 CONSTRAINT fk_rag_batch_artifact FOREIGN KEY(artifact_id) REFERENCES rag_index_artifacts(id),
 CONSTRAINT ck_rag_batch_number CHECK(batch_no>=1 AND batch_count>=1 AND batch_no<=batch_count AND (actual_count IS NULL OR actual_count>=0)),
 CONSTRAINT ck_rag_batch_state CHECK(state IN ('PENDING','VERIFIED')),
 CONSTRAINT ck_rag_batch_receipt CHECK(state<>'VERIFIED' OR (actual_count IS NOT NULL AND result_digest IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE rag_index_cleanup_items (
 id BIGINT NOT NULL AUTO_INCREMENT, remove_job_id BIGINT NOT NULL, artifact_id BIGINT NOT NULL,
 status VARCHAR(16) NOT NULL DEFAULT 'PLANNED', error_code VARCHAR(80) NULL,
 updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_rag_cleanup(remove_job_id,artifact_id),
 CONSTRAINT fk_rag_cleanup_job FOREIGN KEY(remove_job_id) REFERENCES async_jobs(id),
 CONSTRAINT fk_rag_cleanup_artifact FOREIGN KEY(artifact_id) REFERENCES rag_index_artifacts(id),
 CONSTRAINT ck_rag_cleanup_state CHECK(status IN ('PLANNED','DELETED','ERROR'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE rag_index_dispatches (
 id BIGINT NOT NULL AUTO_INCREMENT, job_id BIGINT NOT NULL,
 namespace VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 dispatch_version BIGINT NOT NULL DEFAULT 1, state VARCHAR(16) NOT NULL DEFAULT 'WAITING',
 next_publish_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 publish_owner VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL, lease_until DATETIME(3) NULL,
 publish_failures INT NOT NULL DEFAULT 0,
 last_stream_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
 published_at DATETIME(3) NULL, error_code VARCHAR(80) NULL,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_rag_dispatch_job(job_id), KEY ix_rag_dispatch_due(state,next_publish_at,id),
 CONSTRAINT fk_rag_dispatch_job FOREIGN KEY(job_id) REFERENCES async_jobs(id),
 CONSTRAINT ck_rag_dispatch_version CHECK(dispatch_version>=1 AND publish_failures>=0),
 CONSTRAINT ck_rag_dispatch_state CHECK(state IN ('WAITING','PUBLISHING','SENT','HANDLED')),
 CONSTRAINT ck_rag_dispatch_lease CHECK((state='PUBLISHING' AND publish_owner IS NOT NULL AND lease_until IS NOT NULL) OR (state<>'PUBLISHING' AND publish_owner IS NULL AND lease_until IS NULL)),
 CONSTRAINT ck_rag_dispatch_sent CHECK(state<>'SENT' OR (last_stream_id IS NOT NULL AND published_at IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE rag_index_message_failures (
 id BIGINT NOT NULL AUTO_INCREMENT,
 namespace VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 stream_key VARCHAR(191) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 message_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 payload_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 error_code VARCHAR(80) NOT NULL,
 first_seen DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 last_seen DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), delivery_observations BIGINT NOT NULL DEFAULT 1,
 PRIMARY KEY(id), UNIQUE KEY uk_rag_message_failure(namespace,stream_key,message_id),
 CONSTRAINT ck_rag_message_observations CHECK(delivery_observations>=1)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
