-- Announcement publishing is a separate phase. Each delivered version has an immutable inbox identity.
ALTER TABLE user_notifications
 ADD announcement_version_id BIGINT NULL,
 ADD correction_of_version_id BIGINT NULL,
 ADD withdrawn_at DATETIME(3) NULL,
 ADD UNIQUE KEY uk_notice_recipient_version(user_id,announcement_version_id),
 ADD UNIQUE KEY uk_notice_ack_owner(id,user_id,announcement_version_id),
 ADD CONSTRAINT ck_notice_correction CHECK (correction_of_version_id IS NULL OR
   (announcement_version_id IS NOT NULL AND announcement_version_id<>correction_of_version_id));

CREATE TABLE notification_acknowledgements (
 notification_id BIGINT NOT NULL PRIMARY KEY,
 user_id BIGINT NOT NULL,
 announcement_version_id BIGINT NOT NULL,
 acknowledged_at DATETIME(3) NOT NULL,
 UNIQUE KEY uk_notice_ack_version(user_id,announcement_version_id),
 FOREIGN KEY (notification_id,user_id,announcement_version_id)
   REFERENCES user_notifications(id,user_id,announcement_version_id)
) ENGINE=InnoDB;

-- Promote historic mandatory results without replacing their ID, creation or read time.
UPDATE user_notifications SET priority='IMPORTANT',updated_at=updated_at
 WHERE priority='NORMAL' AND kind IN ('COMMUNITY_DECISION','COMMUNITY_REPORT_RESULT','COMMUNITY_WORKFLOW',
 'SCIENCE_TAKEDOWN','SCIENCE_REVIEW_RESULT','SOURCE_SUSPENDED','SECURITY');

CREATE TRIGGER notice_priority BEFORE INSERT ON user_notifications FOR EACH ROW
 SET NEW.priority=CASE
   WHEN NEW.priority='URGENT' AND NEW.kind NOT IN ('EMERGENCY_MAINTENANCE','MAJOR_SECURITY_RISK') THEN 'IMPORTANT'
   WHEN NEW.priority='NORMAL' AND NEW.kind IN ('COMMUNITY_DECISION','COMMUNITY_REPORT_RESULT','COMMUNITY_WORKFLOW',
     'SCIENCE_TAKEDOWN','SCIENCE_REVIEW_RESULT','SOURCE_SUSPENDED','SECURITY','ACCOUNT_STATUS','ROLE_CHANGED','ROLE_RESULT')
     THEN 'IMPORTANT' ELSE NEW.priority END;
