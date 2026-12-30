-- Preserve K1 raw_cells and the original validation result across skip/restore and linking.
ALTER TABLE knowledge_import_rows
    ADD COLUMN herb_revision_id BIGINT NULL,
    ADD COLUMN draft_name VARCHAR(160) NULL,
    ADD COLUMN skipped BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN lock_version INT NOT NULL DEFAULT 0,
    ADD CONSTRAINT fk_import_herb_revision FOREIGN KEY (herb_revision_id) REFERENCES knowledge_revision_names(revision_id),
    ADD CONSTRAINT ck_import_resolution CHECK (
        (herb_revision_id IS NULL OR (kind='HERB' AND draft_id IS NULL))
        AND (skipped=0 OR (draft_id IS NULL AND herb_revision_id IS NULL))
        AND (draft_name IS NULL OR draft_id IS NOT NULL)
    );
