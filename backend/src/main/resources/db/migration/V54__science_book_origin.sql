-- Provenance of the initial book draft only. Subsequent revisions keep their own file and rights.
ALTER TABLE science_resources
    ADD COLUMN origin_source_id BIGINT NULL,
    ADD COLUMN origin_request_key CHAR(36) CHARACTER SET ascii NULL,
    ADD CONSTRAINT fk_science_origin_source FOREIGN KEY (origin_source_id) REFERENCES source_documents(id),
    ADD CONSTRAINT ck_science_origin_pair CHECK ((origin_source_id IS NULL) = (origin_request_key IS NULL)),
    ADD UNIQUE KEY uq_science_origin_request (submitted_by, origin_request_key);
