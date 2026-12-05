-- Keep all historical decisions while identifying the current independent review round.
ALTER TABLE science_cases ADD COLUMN review_task_floor BIGINT NULL,
    ADD CONSTRAINT fk_science_case_review_floor FOREIGN KEY(revision_id,review_task_floor)
    REFERENCES review_tasks(science_revision_id,id);
