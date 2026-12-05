-- A medical opinion and a case task must belong to the exact frozen science revision.
ALTER TABLE review_tasks ADD UNIQUE KEY uk_review_science_identity(science_revision_id,id);
ALTER TABLE science_cases ADD UNIQUE KEY uk_science_case_revision(revision_id,id);
ALTER TABLE review_tasks ADD CONSTRAINT fk_review_science_case_revision
  FOREIGN KEY(science_revision_id,science_case_id) REFERENCES science_cases(revision_id,id);
ALTER TABLE science_professional_opinions ADD CONSTRAINT fk_science_opinion_task_revision
  FOREIGN KEY(revision_id,review_task_id) REFERENCES review_tasks(science_revision_id,id);
