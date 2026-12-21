-- Request decisions need a durable receipt even when accepting without a reply.
ALTER TABLE dm_requests
 ADD decision_key VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NULL,
 ADD decision_hash BINARY(32) NULL,
 ADD UNIQUE KEY uk_dm_decision_key (recipient_id,decision_key),
 ADD KEY ix_dm_request_history (conversation_id,sender_id,status,cooldown_until),
 ADD CONSTRAINT ck_dm_request_receipt CHECK (
    (decision_key IS NULL AND decision_hash IS NULL) OR
    (decision_key IS NOT NULL AND decision_hash IS NOT NULL AND status IN ('ACCEPTED','REJECTED')));

ALTER TABLE dm_messages ADD KEY ix_dm_sender_window (sender_id,created_at);
