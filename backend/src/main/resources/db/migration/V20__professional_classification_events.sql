-- Keep the existing review history and record both classification contributions.
ALTER TABLE review_events DROP CHECK ck_8965680a0c8cbe29,
 ADD CONSTRAINT ck_review_event_action CHECK(action IN ('CLAIM','APPROVE','REJECT','WITHDRAW','SCOPE_SUPPLEMENT','SCOPE_CONFIRM'));
