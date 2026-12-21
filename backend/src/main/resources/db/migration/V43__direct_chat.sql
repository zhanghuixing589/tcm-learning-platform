-- Store private bytes transactionally. No public URL or reusable file token.
ALTER TABLE dm_attachments ADD image_bytes MEDIUMBLOB NULL,
 ADD UNIQUE KEY uk_dm_one_image(message_id);
ALTER TABLE dm_messages ADD quota_hash BINARY(32) NULL, ADD KEY ix_dm_purge(status,purge_after_at);
ALTER TABLE dm_command_receipts DROP CHECK ck_dm_command;
ALTER TABLE dm_command_receipts ADD CONSTRAINT ck_dm_command_v43 CHECK (
 CHAR_LENGTH(request_key) BETWEEN 8 AND 128 AND
 ((operation IN ('OPEN','FORWARD') AND message_id IS NULL) OR (operation='SEND' AND message_id IS NOT NULL)));
