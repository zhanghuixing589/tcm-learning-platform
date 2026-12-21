CREATE TABLE message_sync_events (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 user_id BIGINT NOT NULL,
 user_seq BIGINT NOT NULL,
 event_type VARCHAR(40) NOT NULL,
 object_type VARCHAR(32) NOT NULL,
 object_id BIGINT NOT NULL,
 object_version BIGINT NOT NULL,
 occurred_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 UNIQUE KEY uk_sync_seq(user_id,user_seq),
 UNIQUE KEY uk_sync_owner(user_id,id),
 KEY ix_sync_age(occurred_at,id),
 CONSTRAINT fk_sync_owner FOREIGN KEY(user_id) REFERENCES user_message_settings(user_id),
 CONSTRAINT ck_sync_seq CHECK(user_seq>0 AND object_version>0)
) ENGINE=InnoDB;

CREATE TABLE message_outbox_events (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 event_key VARCHAR(80) NOT NULL,
 recipient_id BIGINT NOT NULL,
 sync_event_id BIGINT NOT NULL,
 status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
 attempt_count INT NOT NULL DEFAULT 0,
 available_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 lease_until DATETIME(3) NULL,
 run_token CHAR(36) NULL,
 error_code VARCHAR(40) NULL,
 UNIQUE KEY uk_push_key(recipient_id,event_key),
 UNIQUE KEY uk_push_event(recipient_id,sync_event_id),
 KEY ix_push_ready(status,available_at,id),
 KEY ix_push_lease(status,lease_until),
 CONSTRAINT fk_push_event FOREIGN KEY(recipient_id,sync_event_id) REFERENCES message_sync_events(user_id,id),
 CONSTRAINT ck_push_state CHECK(attempt_count>=0 AND (
  (status='RUNNING' AND lease_until IS NOT NULL AND run_token IS NOT NULL) OR
  (status IN ('PENDING','DONE','FAILED') AND lease_until IS NULL AND run_token IS NULL)))
) ENGINE=InnoDB;

-- Enqueue all event sources, including legacy notification writers, in the caller's transaction.
DELIMITER $$
CREATE TRIGGER message_enqueue AFTER INSERT ON message_sync_events FOR EACH ROW
BEGIN
 INSERT INTO message_outbox_events(event_key,recipient_id,sync_event_id)
 VALUES(CONCAT('sync:',NEW.user_seq),NEW.user_id,NEW.id);
END$$
CREATE TRIGGER message_notice_insert AFTER INSERT ON user_notifications FOR EACH ROW
BEGIN

 INSERT INTO user_message_settings(user_id,sync_head) VALUES(NEW.user_id,1)
 ON DUPLICATE KEY UPDATE sync_head=sync_head+1;
 INSERT INTO message_sync_events(user_id,user_seq,event_type,object_type,object_id,object_version)
 SELECT user_id,sync_head,'NOTIFICATION_NEW','NOTIFICATION',NEW.id,sync_head
 FROM user_message_settings WHERE user_id=NEW.user_id;

END$$
CREATE TRIGGER message_notice_update AFTER UPDATE ON user_notifications FOR EACH ROW
BEGIN
 IF NOT (NEW.read_at <=> OLD.read_at AND NEW.hidden_at <=> OLD.hidden_at AND NEW.expires_at <=> OLD.expires_at AND NEW.event_version=OLD.event_version) THEN
 INSERT INTO user_message_settings(user_id,sync_head) VALUES(NEW.user_id,1)
 ON DUPLICATE KEY UPDATE sync_head=sync_head+1;
 INSERT INTO message_sync_events(user_id,user_seq,event_type,object_type,object_id,object_version)
 SELECT user_id,sync_head,'NOTIFICATION_UPDATED','NOTIFICATION',NEW.id,sync_head
 FROM user_message_settings WHERE user_id=NEW.user_id;
 END IF;
END$$
DELIMITER ;
