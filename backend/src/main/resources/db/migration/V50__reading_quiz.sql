ALTER TABLE question_profiles
  ADD reviewer_id BIGINT NULL,
  ADD reviewed_at DATETIME(3) NULL,
  ADD review_note VARCHAR(1000) NULL,
  ADD FOREIGN KEY (reviewer_id) REFERENCES sys_users(id);
ALTER TABLE learning_assessments DROP CHECK ck_affe4292ad1d206b,
  ADD CONSTRAINT ck_assessment_reading CHECK (assessment_type IN ('PLACEMENT','CARD','TOPIC','READING'));
ALTER TABLE quiz_attempts ADD retry_of BIGINT NULL,
  ADD FOREIGN KEY (retry_of) REFERENCES quiz_attempts(id);
