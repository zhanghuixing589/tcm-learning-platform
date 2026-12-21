-- One canonical pair. Create participants before messages and set the tail last.
CREATE TABLE dm_conversations (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 user_low_id BIGINT NOT NULL,
 user_high_id BIGINT NOT NULL,
 status VARCHAR(16) NOT NULL,
 last_seq BIGINT NOT NULL DEFAULT 0,
 last_message_id BIGINT NULL,
 last_message_at DATETIME(3) NULL,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 lock_version BIGINT NOT NULL DEFAULT 0,
 UNIQUE KEY uk_dm_pair (user_low_id,user_high_id),
 UNIQUE KEY uk_dm_pair_binding (id,user_low_id,user_high_id),
 CONSTRAINT fk_dm_low FOREIGN KEY (user_low_id) REFERENCES sys_users(id),
 CONSTRAINT fk_dm_high FOREIGN KEY (user_high_id) REFERENCES sys_users(id),
 CONSTRAINT ck_dm_pair CHECK (user_low_id<user_high_id),
 CONSTRAINT ck_dm_status CHECK (status IN ('REQUESTING','ACTIVE','CLOSED')),
 CONSTRAINT ck_dm_tail CHECK (lock_version>=0 AND
   ((last_seq=0 AND last_message_id IS NULL AND last_message_at IS NULL)
   OR (last_seq>0 AND last_message_id IS NOT NULL AND last_message_at IS NOT NULL)))
) ENGINE=InnoDB;

-- Duplicate the immutable pair only to enforce membership with a composite FK.
CREATE TABLE dm_participants (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 conversation_id BIGINT NOT NULL,
 user_low_id BIGINT NOT NULL,
 user_high_id BIGINT NOT NULL,
 user_id BIGINT NOT NULL,
 last_read_seq BIGINT NOT NULL DEFAULT 0,
 read_ranges JSON NOT NULL DEFAULT (JSON_ARRAY()),
 cleared_before_seq BIGINT NOT NULL DEFAULT 0,
 hidden_before_seq BIGINT NOT NULL DEFAULT 0,
 pinned_at DATETIME(3) NULL,
 muted_until DATETIME(3) NULL,
 mute_forever BOOLEAN NOT NULL DEFAULT FALSE,
 manual_unread BOOLEAN NOT NULL DEFAULT FALSE,
 last_activity_at DATETIME(3) NULL,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 lock_version BIGINT NOT NULL DEFAULT 0,
 UNIQUE KEY uk_dm_member (conversation_id,user_id),
 KEY ix_dm_recent (user_id,pinned_at,last_activity_at,conversation_id),
 CONSTRAINT fk_dm_member_pair FOREIGN KEY (conversation_id,user_low_id,user_high_id)
   REFERENCES dm_conversations(id,user_low_id,user_high_id),
 CONSTRAINT ck_dm_member CHECK (user_id IN (user_low_id,user_high_id)),
 CONSTRAINT ck_dm_progress CHECK (last_read_seq>=0 AND cleared_before_seq>=0 AND hidden_before_seq>=0
   AND lock_version>=0 AND JSON_TYPE(read_ranges)='ARRAY'),
 CONSTRAINT ck_dm_mute CHECK (manual_unread IN (0,1) AND mute_forever IN (0,1)
   AND (mute_forever=0 OR muted_until IS NULL))
) ENGINE=InnoDB;

CREATE TABLE dm_messages (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 conversation_id BIGINT NOT NULL,
 seq_no BIGINT NOT NULL,
 sender_id BIGINT NOT NULL,
 client_message_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 payload_hash BINARY(32) NOT NULL,
 message_type VARCHAR(16) NOT NULL,
 content_text TEXT NULL,
 reply_to_message_id BIGINT NULL,
 forwarded BOOLEAN NOT NULL DEFAULT FALSE,
 status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
 recalled_at DATETIME(3) NULL,
 purge_after_at DATETIME(3) NULL,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 lock_version BIGINT NOT NULL DEFAULT 0,
 UNIQUE KEY uk_dm_seq (conversation_id,seq_no),
 UNIQUE KEY uk_dm_client (sender_id,client_message_id),
 UNIQUE KEY uk_dm_message_binding (conversation_id,id),
 UNIQUE KEY uk_dm_message_author (conversation_id,id,sender_id),
 UNIQUE KEY uk_dm_message_tail (conversation_id,id,seq_no),
 KEY ix_dm_history (conversation_id,created_at,id),
 CONSTRAINT fk_dm_sender FOREIGN KEY (conversation_id,sender_id) REFERENCES dm_participants(conversation_id,user_id),
 CONSTRAINT fk_dm_reply FOREIGN KEY (conversation_id,reply_to_message_id) REFERENCES dm_messages(conversation_id,id),
 CONSTRAINT ck_dm_message CHECK (seq_no>0 AND lock_version>=0 AND forwarded IN (0,1)
   AND CHAR_LENGTH(TRIM(client_message_id))>0 AND message_type IN ('TEXT','IMAGE','SHARE')),
 CONSTRAINT ck_dm_recall CHECK ((status='ACTIVE' AND recalled_at IS NULL)
   OR (status='RECALLED' AND recalled_at IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

ALTER TABLE dm_conversations ADD CONSTRAINT fk_dm_tail
 FOREIGN KEY (id,last_message_id,last_seq) REFERENCES dm_messages(conversation_id,id,seq_no);

CREATE TABLE dm_message_hides (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 conversation_id BIGINT NOT NULL,
 message_id BIGINT NOT NULL,
 user_id BIGINT NOT NULL,
 hidden_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 UNIQUE KEY uk_dm_hide (user_id,message_id),
 KEY ix_dm_hidden_message (message_id,user_id),
 CONSTRAINT fk_dm_hide_message FOREIGN KEY (conversation_id,message_id) REFERENCES dm_messages(conversation_id,id),
 CONSTRAINT fk_dm_hide_member FOREIGN KEY (conversation_id,user_id) REFERENCES dm_participants(conversation_id,user_id)
) ENGINE=InnoDB;

CREATE TABLE dm_requests (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 conversation_id BIGINT NOT NULL,
 sender_id BIGINT NOT NULL,
 recipient_id BIGINT NOT NULL,
 first_message_id BIGINT NOT NULL,
 status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
 decided_at DATETIME(3) NULL,
 cooldown_until DATETIME(3) NULL,
 pending_slot TINYINT GENERATED ALWAYS AS (IF(status='PENDING',1,NULL)) STORED,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 lock_version BIGINT NOT NULL DEFAULT 0,
 UNIQUE KEY uk_dm_first (first_message_id),
 UNIQUE KEY uk_dm_pending (conversation_id,pending_slot),
 KEY ix_dm_incoming (recipient_id,status,created_at),
 KEY ix_dm_daily (sender_id,created_at),
 CONSTRAINT fk_dm_first_sender FOREIGN KEY (conversation_id,first_message_id,sender_id)
   REFERENCES dm_messages(conversation_id,id,sender_id),
 CONSTRAINT fk_dm_recipient FOREIGN KEY (conversation_id,recipient_id) REFERENCES dm_participants(conversation_id,user_id),
 CONSTRAINT ck_dm_request CHECK (sender_id<>recipient_id AND lock_version>=0 AND (
   (status='PENDING' AND decided_at IS NULL AND cooldown_until IS NULL)
   OR (status IN ('ACCEPTED','BLOCKED') AND decided_at IS NOT NULL AND cooldown_until IS NULL)
   OR (status='REJECTED' AND decided_at IS NOT NULL AND cooldown_until IS NOT NULL AND cooldown_until>decided_at)))
) ENGINE=InnoDB;

CREATE TABLE user_blocks (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 blocker_id BIGINT NOT NULL,
 blocked_id BIGINT NOT NULL,
 blocked_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 released_at DATETIME(3) NULL,
 active_slot TINYINT GENERATED ALWAYS AS (IF(released_at IS NULL,1,NULL)) STORED,
 UNIQUE KEY uk_dm_block (blocker_id,blocked_id,active_slot),
 KEY ix_dm_block_reverse (blocked_id,blocker_id,active_slot),
 CONSTRAINT fk_dm_blocker FOREIGN KEY (blocker_id) REFERENCES sys_users(id),
 CONSTRAINT fk_dm_blocked FOREIGN KEY (blocked_id) REFERENCES sys_users(id),
 CONSTRAINT ck_dm_block CHECK (blocker_id<>blocked_id AND (released_at IS NULL OR released_at>=blocked_at))
) ENGINE=InnoDB;

CREATE TABLE dm_attachments (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 owner_id BIGINT NOT NULL,
 conversation_id BIGINT NULL,
 message_id BIGINT NULL,
 object_key VARCHAR(255) COLLATE utf8mb4_bin NOT NULL,
 media_type VARCHAR(32) NOT NULL,
 byte_size BIGINT NOT NULL,
 checksum BINARY(32) NOT NULL,
 status VARCHAR(16) NOT NULL,
 expires_at DATETIME(3) NULL,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 lock_version BIGINT NOT NULL DEFAULT 0,
 UNIQUE KEY uk_dm_object (object_key),
 KEY ix_dm_temp (status,expires_at),
 KEY ix_dm_attachment (message_id),
 CONSTRAINT fk_dm_attachment_owner FOREIGN KEY (owner_id) REFERENCES sys_users(id),
 CONSTRAINT fk_dm_attachment_author FOREIGN KEY (conversation_id,message_id,owner_id)
   REFERENCES dm_messages(conversation_id,id,sender_id),
 CONSTRAINT ck_dm_image CHECK (media_type IN ('image/jpeg','image/png','image/webp') AND byte_size>0 AND lock_version>=0),
 CONSTRAINT ck_dm_attachment CHECK (
   (status IN ('TEMP','EXPIRED') AND message_id IS NULL AND conversation_id IS NULL AND expires_at IS NOT NULL)
   OR (status='BOUND' AND message_id IS NOT NULL AND conversation_id IS NOT NULL AND expires_at IS NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE dm_message_shares (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 message_id BIGINT NOT NULL,
 target_type VARCHAR(16) NOT NULL,
 target_id BIGINT NOT NULL,
 target_version_id BIGINT NULL,
 note TEXT NULL,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 UNIQUE KEY uk_dm_share (message_id),
 KEY ix_dm_target (target_type,target_id),
 CONSTRAINT fk_dm_share FOREIGN KEY (message_id) REFERENCES dm_messages(id),
 CONSTRAINT ck_dm_target CHECK (target_id>0 AND (target_version_id IS NULL OR target_version_id>0)
   AND target_type IN ('HERB','FORMULA','CONCEPT','SCIENCE','POST','CIRCLE','USER'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
