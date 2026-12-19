-- Legacy rows retain an unknown last-read time until their next save.
ALTER TABLE science_reading_progress
  ADD COLUMN updated_at DATETIME(3) NULL,
  ADD INDEX ix_science_recent (user_id, updated_at DESC, revision_id DESC);
