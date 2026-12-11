-- Preserve existing legacy floor/tombstone exposure. This is a listing projection,
-- not a fabricated first-publication date. New never-public held comments use 0.
ALTER TABLE community_comments
 ADD public_floor TINYINT NOT NULL DEFAULT 1,
 ADD CONSTRAINT ck_comment_public_floor CHECK(public_floor IN (0,1)),
 ADD KEY ix_comment_public_floor(resource_id,public_floor,root_comment_id,created_at,id);
