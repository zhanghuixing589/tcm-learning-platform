CREATE TABLE knowledge_import_batches (
 id BIGINT PRIMARY KEY AUTO_INCREMENT,
 owner_id BIGINT NOT NULL,
 fingerprint CHAR(64) NOT NULL,
 filename VARCHAR(255) NOT NULL,
 headers JSON NOT NULL,
 field_mapping JSON NOT NULL,
 row_count INT NOT NULL,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 UNIQUE KEY uq_import_file(owner_id,fingerprint),
 INDEX ix_import_owner(owner_id,id),
 FOREIGN KEY(owner_id) REFERENCES sys_users(id)
);
CREATE TABLE knowledge_import_rows (
 batch_id BIGINT NOT NULL,
 row_no INT NOT NULL,
 raw_cells JSON NOT NULL,
 kind VARCHAR(24) NOT NULL,
 entry_name VARCHAR(160) NOT NULL,
 issue VARCHAR(32) NOT NULL,
 draft_id BIGINT NULL,
 PRIMARY KEY(batch_id,row_no),
 INDEX ix_import_issue(batch_id,issue,row_no),
 INDEX ix_import_name(batch_id,kind,entry_name),
 UNIQUE KEY uq_import_draft(draft_id),
 FOREIGN KEY(batch_id) REFERENCES knowledge_import_batches(id),
 FOREIGN KEY(draft_id) REFERENCES knowledge_entries(resource_id)
);
