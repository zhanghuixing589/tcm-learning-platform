-- Complete Q1 check ledger without rewriting V35 already exercised by isolated acceptance.
-- No check is started and no generation is activated by this migration.
ALTER TABLE rag_index_generations
 ADD COLUMN check_state VARCHAR(16) NOT NULL DEFAULT 'IDLE',
 ADD COLUMN check_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
 ADD COLUMN check_catalog_version BIGINT NULL,
 ADD COLUMN check_build_epoch BIGINT NULL,
 ADD COLUMN check_manifest_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
 ADD COLUMN check_lease_until DATETIME(3) NULL,
 ADD COLUMN check_cursor BIGINT NULL,
 ADD COLUMN checked_at DATETIME(3) NULL,
 ADD UNIQUE KEY uk_rag_generation_check_id(check_id),
 ADD KEY ix_rag_generation_check_lease(check_state,check_lease_until),
 ADD CONSTRAINT ck_rag_generation_check_state CHECK(check_state IN ('IDLE','RUNNING','PASSED','FAILED')),
 ADD CONSTRAINT ck_rag_generation_check_values CHECK(
  (check_catalog_version IS NULL OR check_catalog_version>=0) AND
  (check_build_epoch IS NULL OR check_build_epoch>=1) AND
  (check_cursor IS NULL OR check_cursor>=0)),
 ADD CONSTRAINT ck_rag_generation_check_running CHECK(check_state<>'RUNNING' OR
  (check_id IS NOT NULL AND check_catalog_version IS NOT NULL AND check_build_epoch IS NOT NULL AND check_lease_until IS NOT NULL)),
 ADD CONSTRAINT ck_rag_generation_check_passed CHECK(check_state<>'PASSED' OR
  (check_id IS NOT NULL AND check_catalog_version IS NOT NULL AND check_build_epoch IS NOT NULL AND check_manifest_hash IS NOT NULL AND checked_at IS NOT NULL AND check_lease_until IS NULL));
