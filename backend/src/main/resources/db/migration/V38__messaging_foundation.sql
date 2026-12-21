-- Register capabilities without granting them to any existing role.
INSERT INTO sys_permissions(code, name) VALUES
 ('notification:manage','消息公告管理'),
 ('notification:review','消息公告审核'),
 ('notification:publish','消息公告发布'),
 ('notification:template:manage','通知模板管理'),
 ('notification:delivery:manage','通知投递管理'),
 ('message:case:manage','私信案件处理'),
 ('message:evidence:read','私信案件证据读取'),
 ('message:appeal:review','私信申诉复核'),
 ('message:penalty:review','私信重大处罚复核'),
 ('message:risk-policy:manage','私信风控规则管理'),
 ('message:statistics:read','消息汇总统计'),
 ('message:audit:read','消息操作审计');

-- Preserve original IDs, event keys, read timestamps and the V28 appeal clock.
-- Legacy writers can omit every new column. Target FKs arrive with their owning tables.
ALTER TABLE user_notifications
 ADD category VARCHAR(40) NULL,
 ADD subcategory VARCHAR(40) NULL,
 ADD priority VARCHAR(16) NOT NULL DEFAULT 'NORMAL',
 ADD requires_ack BOOLEAN NOT NULL DEFAULT FALSE,
 ADD last_event_at DATETIME(3) NULL,
 ADD hidden_at DATETIME(3) NULL,
 ADD expires_at DATETIME(3) NULL,
 ADD event_version BIGINT NOT NULL DEFAULT 0,
 ADD read_event_version BIGINT NOT NULL DEFAULT 0,
 ADD CONSTRAINT ck_notice_priority CHECK (priority IN ('NORMAL','IMPORTANT','URGENT')),
 ADD CONSTRAINT ck_notice_ack CHECK (requires_ack IN (0,1) AND (requires_ack=0 OR priority<>'NORMAL')),
 ADD CONSTRAINT ck_notice_versions CHECK (read_event_version BETWEEN 0 AND event_version),
 ADD INDEX ix_notice_category (user_id, category, hidden_at, last_event_at, id),
 ADD INDEX ix_notice_inbox (user_id, hidden_at, id);

CREATE TABLE user_message_settings (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 user_id BIGINT NOT NULL,
 dm_scope VARCHAR(16) NOT NULL DEFAULT 'EVERYONE',
 mention_scope VARCHAR(16) NOT NULL DEFAULT 'EVERYONE',
 request_alert BOOLEAN NOT NULL DEFAULT TRUE,
 preview_enabled BOOLEAN NOT NULL DEFAULT FALSE,
 toast_enabled BOOLEAN NOT NULL DEFAULT TRUE,
 dm_sound BOOLEAN NOT NULL DEFAULT FALSE,
 notice_sound BOOLEAN NOT NULL DEFAULT FALSE,
 desktop_enabled BOOLEAN NOT NULL DEFAULT FALSE,
 send_shortcut VARCHAR(16) NOT NULL DEFAULT 'ENTER',
 save_drafts BOOLEAN NOT NULL DEFAULT TRUE,
 retention_mode VARCHAR(8) NOT NULL DEFAULT 'OFF',
 sync_head BIGINT NOT NULL DEFAULT 0,
 lock_version BIGINT NOT NULL DEFAULT 0,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 UNIQUE KEY uk_msg_settings_user (user_id),
 CONSTRAINT fk_msg_settings_user FOREIGN KEY (user_id) REFERENCES sys_users(id),
 CONSTRAINT ck_msg_settings_scope CHECK (
   dm_scope IN ('EVERYONE','FOLLOWING','MUTUAL','NOBODY') AND
   mention_scope IN ('EVERYONE','FOLLOWING','MUTUAL','NOBODY')),
 CONSTRAINT ck_msg_settings_flags CHECK (
   request_alert IN (0,1) AND preview_enabled IN (0,1) AND toast_enabled IN (0,1)
   AND dm_sound IN (0,1) AND notice_sound IN (0,1) AND desktop_enabled IN (0,1) AND save_drafts IN (0,1)),
 CONSTRAINT ck_msg_settings_retention CHECK (retention_mode IN ('OFF','D30','D90','D180','Y1')),
 CONSTRAINT ck_msg_settings_version CHECK (sync_head>=0 AND lock_version>=0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
