-- The implemented content resource schema has a published pointer only.
-- Add a separate, typed candidate pointer; never move the safe published head.
ALTER TABLE content_resources
 ADD candidate_revision_id BIGINT NULL,
 ADD KEY ix_resource_candidate(id,candidate_revision_id),
 ADD CONSTRAINT fk_resource_candidate_revision FOREIGN KEY(id,candidate_revision_id) REFERENCES content_revisions(resource_id,id);
