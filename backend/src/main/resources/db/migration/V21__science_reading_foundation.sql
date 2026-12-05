-- Separate business identity from immutable, shareable file processing products.
-- No source, evidence, parse or edition IDs are rewritten. No automatic publication.
CREATE TABLE file_processing_products (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  file_id BIGINT NOT NULL,
  file_sha256 CHAR(64) NOT NULL,
  processor_version VARCHAR(100) NOT NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'QUEUED',
  reading_edition_id BIGINT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_product_file(id,file_id),
  UNIQUE KEY uk_product_edition(reading_edition_id),
  KEY ix_product_reuse(file_id,file_sha256,processor_version,status),
  CONSTRAINT fk_product_file FOREIGN KEY(file_id) REFERENCES file_objects(id),
  CONSTRAINT ck_product_status CHECK(status IN ('QUEUED','RUNNING','SUCCEEDED','FAILED')),
  CONSTRAINT ck_product_ready CHECK(status <> 'SUCCEEDED' OR reading_edition_id IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

ALTER TABLE source_reading_editions
  MODIFY document_id BIGINT NULL,
  MODIFY processing_run_id BIGINT NULL,
  ADD COLUMN file_product_id BIGINT NULL,
  ADD UNIQUE KEY uk_edition_product(file_product_id,id),
  ADD CONSTRAINT fk_edition_product FOREIGN KEY(file_product_id) REFERENCES file_processing_products(id),
  ADD CONSTRAINT ck_edition_business_target CHECK(
    (document_id IS NOT NULL AND processing_run_id IS NOT NULL AND file_product_id IS NULL)
    OR (document_id IS NULL AND processing_run_id IS NULL AND parse_run_id IS NULL AND file_product_id IS NOT NULL));
ALTER TABLE file_processing_products ADD CONSTRAINT fk_product_edition FOREIGN KEY(reading_edition_id) REFERENCES source_reading_editions(id);

CREATE TABLE science_resources (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  submitted_by BIGINT NOT NULL,
  current_revision_id BIGINT NULL,
  published_revision_id BIGINT NULL,
  publication_state VARCHAR(16) NOT NULL DEFAULT 'DRAFT',
  lock_version INT NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  CONSTRAINT fk_science_owner FOREIGN KEY(submitted_by) REFERENCES sys_users(id),
  CONSTRAINT ck_science_publication CHECK(publication_state IN ('DRAFT','PUBLISHED','SUSPENDED','ARCHIVED')),
  CONSTRAINT ck_science_published CHECK(publication_state <> 'PUBLISHED' OR published_revision_id IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE science_revisions (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  resource_id BIGINT NOT NULL,
  version_no INT NOT NULL,
  file_id BIGINT NOT NULL,
  title VARCHAR(240) NOT NULL,
  rights JSON NOT NULL,
  submitted_by BIGINT NOT NULL,
  review_state VARCHAR(16) NOT NULL DEFAULT 'DRAFT',
  professional_state VARCHAR(24) NOT NULL DEFAULT 'UNDETERMINED',
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_science_revision(resource_id,id),
  UNIQUE KEY uk_science_revision_file(id,file_id),
  UNIQUE KEY uk_science_version(resource_id,version_no),
  CONSTRAINT fk_science_revision_resource FOREIGN KEY(resource_id) REFERENCES science_resources(id),
  CONSTRAINT fk_science_revision_file FOREIGN KEY(file_id) REFERENCES file_objects(id),
  CONSTRAINT fk_science_revision_owner FOREIGN KEY(submitted_by) REFERENCES sys_users(id),
  CONSTRAINT ck_science_version CHECK(version_no > 0),
  CONSTRAINT ck_science_review CHECK(review_state IN ('DRAFT','IN_REVIEW','APPROVED','REJECTED','WITHDRAWN')),
  CONSTRAINT ck_science_professional CHECK(professional_state IN ('UNDETERMINED','REQUIRED','IN_REVIEW','APPROVED','REJECTED','NOT_REQUIRED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
ALTER TABLE science_resources
  ADD CONSTRAINT fk_science_current FOREIGN KEY(id,current_revision_id) REFERENCES science_revisions(resource_id,id),
  ADD CONSTRAINT fk_science_published FOREIGN KEY(id,published_revision_id) REFERENCES science_revisions(resource_id,id);
CREATE TABLE science_revision_processing (
  revision_id BIGINT NOT NULL PRIMARY KEY,
  file_id BIGINT NOT NULL,
  product_id BIGINT NOT NULL,
  CONSTRAINT fk_science_processing_revision FOREIGN KEY(revision_id,file_id) REFERENCES science_revisions(id,file_id),
  CONSTRAINT fk_science_processing_product FOREIGN KEY(product_id,file_id) REFERENCES file_processing_products(id,file_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
ALTER TABLE async_jobs
  ADD COLUMN science_revision_id BIGINT NULL,
  ADD COLUMN file_product_id BIGINT NULL,
  ADD CONSTRAINT fk_job_science FOREIGN KEY(science_revision_id) REFERENCES science_revisions(id),
  ADD CONSTRAINT fk_job_product FOREIGN KEY(file_product_id) REFERENCES file_processing_products(id),
  ADD CONSTRAINT ck_job_science_target CHECK(
    (science_revision_id IS NULL AND file_product_id IS NULL AND job_type <> 'SCIENCE_PROCESS')
    OR (science_revision_id IS NOT NULL AND file_product_id IS NOT NULL AND document_id IS NULL AND revision_id IS NULL AND job_type='SCIENCE_PROCESS'));
CREATE TABLE science_reading_progress (
  user_id BIGINT NOT NULL,
  revision_id BIGINT NOT NULL,
  edition_id BIGINT NOT NULL,
  unit_id BIGINT NOT NULL,
  block_id BIGINT NULL,
  text_offset INT NOT NULL DEFAULT 0,
  page_number INT NULL,
  font_size INT NOT NULL DEFAULT 18,
  reading_mode VARCHAR(24) NOT NULL,
  lock_version INT NOT NULL DEFAULT 0,
  PRIMARY KEY(user_id,revision_id,edition_id),
  CONSTRAINT fk_science_progress_user FOREIGN KEY(user_id) REFERENCES sys_users(id),
  CONSTRAINT fk_science_progress_revision FOREIGN KEY(revision_id) REFERENCES science_revisions(id),
  CONSTRAINT fk_science_progress_unit FOREIGN KEY(edition_id,unit_id) REFERENCES source_reading_units(edition_id,id),
  CONSTRAINT fk_science_progress_block FOREIGN KEY(edition_id,block_id) REFERENCES source_reading_blocks(edition_id,id),
  CONSTRAINT ck_science_progress CHECK(text_offset>=0 AND font_size BETWEEN 14 AND 32 AND lock_version>=0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
-- Explicit per-business impact records; normal business suspension never fans out by file_id.
CREATE TABLE file_risk_impacts (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  file_id BIGINT NOT NULL,
  document_id BIGINT NULL,
  science_revision_id BIGINT NULL,
  reason VARCHAR(1000) NOT NULL,
  recorded_by BIGINT NOT NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  CONSTRAINT fk_file_risk_file FOREIGN KEY(file_id) REFERENCES file_objects(id),
  CONSTRAINT fk_file_risk_source FOREIGN KEY(document_id) REFERENCES source_documents(id),
  CONSTRAINT fk_file_risk_science FOREIGN KEY(science_revision_id) REFERENCES science_revisions(id),
  CONSTRAINT fk_file_risk_actor FOREIGN KEY(recorded_by) REFERENCES sys_users(id),
  CONSTRAINT ck_file_risk_target CHECK((document_id IS NOT NULL)+(science_revision_id IS NOT NULL)=1),
  CONSTRAINT ck_file_risk_status CHECK(status IN ('PENDING','RESOLVED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
