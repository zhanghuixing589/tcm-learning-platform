-- Q0 foundation only: no active generation, no external connections, no inferred old anchors.
CREATE TABLE rag_index_generations (
 id BIGINT NOT NULL AUTO_INCREMENT,
 generation VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 config_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 config JSON NOT NULL,
 status VARCHAR(16) NOT NULL DEFAULT 'BUILDING',
 manifest_hash CHAR(64) NULL,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_rag_generation(generation), UNIQUE KEY uk_rag_config(config_hash),
 CONSTRAINT ck_rag_generation_status CHECK(status IN ('BUILDING','READY','ACTIVE','RETIRED','FAILED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE rag_index_head (
 id TINYINT NOT NULL,
 active_generation_id BIGINT NULL,
 lock_version INT NOT NULL DEFAULT 0,
 updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id),
 CONSTRAINT ck_rag_head_single CHECK(id=1),
 CONSTRAINT ck_rag_head_version CHECK(lock_version>=0),
 CONSTRAINT fk_rag_head_generation FOREIGN KEY(active_generation_id) REFERENCES rag_index_generations(id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
INSERT INTO rag_index_head(id) VALUES(1);

CREATE TABLE rag_index_artifacts (
 id BIGINT NOT NULL AUTO_INCREMENT,
 generation_id BIGINT NOT NULL,
 job_id BIGINT NOT NULL,
 attempt_id BIGINT NOT NULL,
 revision_id BIGINT NOT NULL,
 channel VARCHAR(16) NOT NULL,
 status VARCHAR(20) NOT NULL DEFAULT 'STAGING',
 content_hash CHAR(64) NOT NULL,
 expected_count INT NOT NULL,
 actual_count INT NULL,
 storage_key VARCHAR(191) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 result_digest CHAR(64) NULL,
 error_code VARCHAR(80) NULL,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 PRIMARY KEY(id), UNIQUE KEY uk_rag_attempt_channel(attempt_id,channel), UNIQUE KEY uk_rag_storage(storage_key),
 KEY ix_rag_artifact_eligible(generation_id,status,revision_id,channel),
 CONSTRAINT fk_rag_artifact_generation FOREIGN KEY(generation_id) REFERENCES rag_index_generations(id) ON DELETE RESTRICT,
 CONSTRAINT fk_rag_artifact_job FOREIGN KEY(job_id) REFERENCES async_jobs(id) ON DELETE RESTRICT,
 CONSTRAINT fk_rag_artifact_attempt FOREIGN KEY(attempt_id) REFERENCES async_job_attempts(id) ON DELETE RESTRICT,
 CONSTRAINT fk_rag_artifact_revision FOREIGN KEY(revision_id) REFERENCES content_revisions(id) ON DELETE RESTRICT,
 CONSTRAINT ck_rag_artifact_channel CHECK(channel IN ('VECTOR','GRAPH')),
 CONSTRAINT ck_rag_artifact_status CHECK(status IN ('STAGING','READY','FAILED','REJECTED','RETIRED','DELETE_PENDING','DELETED')),
 CONSTRAINT ck_rag_artifact_counts CHECK(expected_count>=0 AND (actual_count IS NULL OR actual_count>=0))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

ALTER TABLE qa_retrieval_hits
 ADD COLUMN artifact_id BIGINT NULL,
 ADD COLUMN evidence_id BIGINT NULL,
 ADD COLUMN document_id BIGINT NULL,
 ADD COLUMN parse_run_id BIGINT NULL,
 ADD COLUMN reading_edition_id BIGINT NULL,
 ADD COLUMN locator JSON NULL,
 ADD COLUMN quote_hash CHAR(64) NULL,
 ADD CONSTRAINT fk_qa_hit_artifact FOREIGN KEY(artifact_id) REFERENCES rag_index_artifacts(id) ON DELETE RESTRICT,
 ADD CONSTRAINT fk_qa_hit_evidence FOREIGN KEY(revision_id,evidence_id) REFERENCES revision_evidence(revision_id,id) ON DELETE RESTRICT,
 ADD CONSTRAINT fk_qa_hit_document FOREIGN KEY(document_id) REFERENCES source_documents(id) ON DELETE RESTRICT,
 ADD CONSTRAINT fk_qa_hit_parse FOREIGN KEY(document_id,parse_run_id) REFERENCES document_parse_runs(document_id,id) ON DELETE RESTRICT,
 ADD CONSTRAINT fk_qa_hit_reading FOREIGN KEY(document_id,reading_edition_id) REFERENCES source_reading_editions(document_id,id) ON DELETE RESTRICT;

ALTER TABLE qa_citations
 ADD COLUMN evidence_id BIGINT NULL,
 ADD COLUMN document_id BIGINT NULL,
 ADD COLUMN parse_run_id BIGINT NULL,
 ADD COLUMN reading_edition_id BIGINT NULL,
 ADD COLUMN locator JSON NULL,
 ADD COLUMN quote_hash CHAR(64) NULL,
 ADD CONSTRAINT fk_qa_cite_evidence FOREIGN KEY(revision_id,evidence_id) REFERENCES revision_evidence(revision_id,id) ON DELETE RESTRICT,
 ADD CONSTRAINT fk_qa_cite_document FOREIGN KEY(document_id) REFERENCES source_documents(id) ON DELETE RESTRICT,
 ADD CONSTRAINT fk_qa_cite_parse FOREIGN KEY(document_id,parse_run_id) REFERENCES document_parse_runs(document_id,id) ON DELETE RESTRICT,
 ADD CONSTRAINT fk_qa_cite_reading FOREIGN KEY(document_id,reading_edition_id) REFERENCES source_reading_editions(document_id,id) ON DELETE RESTRICT;
