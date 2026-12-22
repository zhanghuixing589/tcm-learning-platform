-- Published interaction history is separate from delivery/read state.
CREATE TABLE notification_events (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 event_key VARCHAR(120) NOT NULL,
 recipient_id BIGINT NOT NULL,
 actor_id BIGINT NOT NULL,
 kind VARCHAR(40) NOT NULL,
 target_type VARCHAR(16) NOT NULL,
 target_id BIGINT NOT NULL,
 occurred_at DATETIME(3) NOT NULL,
 UNIQUE KEY uk_interaction_event(recipient_id,event_key),
 KEY ix_interaction_actor(recipient_id,actor_id,kind,occurred_at),
 FOREIGN KEY(recipient_id) REFERENCES sys_users(id),
 FOREIGN KEY(actor_id) REFERENCES sys_users(id),
 CHECK(recipient_id<>actor_id AND target_id>0)
) ENGINE=InnoDB;

CREATE TABLE notification_aggregates (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 recipient_id BIGINT NOT NULL,
 kind VARCHAR(40) NOT NULL,
 target_type VARCHAR(16) NOT NULL,
 target_id BIGINT NOT NULL,
 day_key DATE NOT NULL,
 active_count BIGINT NOT NULL DEFAULT 0,
 event_version BIGINT NOT NULL DEFAULT 0,
 last_event_at DATETIME(3) NOT NULL,
 UNIQUE KEY uk_daily_notification(recipient_id,kind,target_type,target_id,day_key),
 UNIQUE KEY uk_aggregate_owner(recipient_id,id),
 FOREIGN KEY(recipient_id) REFERENCES sys_users(id),
 CHECK(active_count>=0 AND event_version>=0 AND kind IN ('POST_LIKE','COMMENT_LIKE','BOOKMARK'))
) ENGINE=InnoDB;

CREATE TABLE notification_aggregate_items (
 aggregate_id BIGINT NOT NULL,
 actor_id BIGINT NOT NULL,
 event_id BIGINT NOT NULL,
 active BOOLEAN NOT NULL,
 added_version BIGINT NOT NULL,
 added_seq BIGINT NOT NULL,
 removed_version BIGINT NULL,
 silent BOOLEAN NOT NULL DEFAULT FALSE,
 PRIMARY KEY(aggregate_id,actor_id),
 UNIQUE KEY uk_member_event(event_id),
 KEY ix_member_version(aggregate_id,active,added_version),
 FOREIGN KEY(aggregate_id) REFERENCES notification_aggregates(id),
 FOREIGN KEY(actor_id) REFERENCES sys_users(id),
 FOREIGN KEY(event_id) REFERENCES notification_events(id),
 CHECK(added_version>0 AND added_seq>0 AND active IN (0,1))
) ENGINE=InnoDB;

CREATE TABLE community_comment_likes (
 comment_id BIGINT NOT NULL,
 user_id BIGINT NOT NULL,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY(comment_id,user_id),
 FOREIGN KEY(comment_id) REFERENCES community_comments(id),
 FOREIGN KEY(user_id) REFERENCES sys_users(id)
) ENGINE=InnoDB;

CREATE TABLE content_mention_revisions (
 target_type VARCHAR(16) NOT NULL,
 target_id BIGINT NOT NULL,
 revision_id BIGINT NOT NULL,
 mentioned_user_id BIGINT NOT NULL,
 offsets JSON NOT NULL,
 PRIMARY KEY(target_type,revision_id,mentioned_user_id),
 KEY ix_mention_revision(target_type,target_id,revision_id),
 FOREIGN KEY(mentioned_user_id) REFERENCES sys_users(id),
 CHECK(target_type IN ('POST','ARTICLE','COMMENT'))
) ENGINE=InnoDB;

CREATE TABLE content_mentions (
 target_type VARCHAR(16) NOT NULL,
 target_id BIGINT NOT NULL,
 mentioned_user_id BIGINT NOT NULL,
 revision_id BIGINT NOT NULL,
 offsets JSON NOT NULL,
 active BOOLEAN NOT NULL,
 notified_at DATETIME(3) NULL,
 PRIMARY KEY(target_type,target_id,mentioned_user_id),
 FOREIGN KEY(mentioned_user_id) REFERENCES sys_users(id),
 CHECK(active IN (0,1))
) ENGINE=InnoDB;

CREATE TABLE notification_mutes (
 user_id BIGINT NOT NULL,
 target_type VARCHAR(16) NOT NULL,
 target_id BIGINT NOT NULL,
 muted_at DATETIME(3) NOT NULL,
 released_at DATETIME(3) NULL,
 PRIMARY KEY(user_id,target_type,target_id),
 FOREIGN KEY(user_id) REFERENCES sys_users(id),
 FOREIGN KEY(target_id) REFERENCES content_resources(id)
) ENGINE=InnoDB;

ALTER TABLE user_notifications
 ADD aggregate_id BIGINT NULL,
 ADD interaction_actor_id BIGINT NULL,
 ADD interaction_comment_id BIGINT NULL,
 ADD UNIQUE KEY uk_notification_aggregate(user_id,aggregate_id),
 ADD FOREIGN KEY(user_id,aggregate_id) REFERENCES notification_aggregates(recipient_id,id),
 ADD FOREIGN KEY(interaction_actor_id) REFERENCES sys_users(id),
 ADD FOREIGN KEY(interaction_comment_id) REFERENCES community_comments(id);

UPDATE user_notifications n JOIN community_comments c ON n.event_key=CONCAT('comment-published:',c.id)
 SET n.category='INTERACTION',n.subcategory='COMMENTS',n.interaction_actor_id=c.user_id,n.interaction_comment_id=c.id
 WHERE n.kind IN ('POST_COMMENT','COMMENT_REPLY') AND n.resource_id=c.resource_id;

ALTER TABLE message_sync_events ADD INDEX ix_notice_snapshot(user_id,object_type,object_id,event_type,user_seq);

ALTER TABLE user_message_settings ADD interaction_disabled JSON NULL;
