ALTER TABLE user_message_settings
 ADD badge_enabled BOOLEAN NOT NULL DEFAULT TRUE,
 ADD announcements_enabled BOOLEAN NOT NULL DEFAULT TRUE,
 ADD circles_enabled BOOLEAN NOT NULL DEFAULT TRUE,
 ADD tasks_enabled BOOLEAN NOT NULL DEFAULT TRUE,
 ADD quiet_mode VARCHAR(10) NOT NULL DEFAULT 'OFF',
 ADD quiet_until DATETIME(3) NULL,
 ADD quiet_start CHAR(5) NOT NULL DEFAULT '22:00',
 ADD quiet_end CHAR(5) NOT NULL DEFAULT '08:00',
 ADD CONSTRAINT ck_message_quiet CHECK (
   quiet_mode IN ('OFF','H1','H8','H24','DAILY','ALWAYS')
   AND ((quiet_mode IN ('H1','H8','H24')) = (quiet_until IS NOT NULL))
   AND (quiet_mode <> 'DAILY' OR quiet_start <> quiet_end)),
 ADD INDEX ix_message_retention(retention_mode,user_id);
