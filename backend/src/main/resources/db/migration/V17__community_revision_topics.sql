CREATE TABLE community_revision_topics (
 revision_id BIGINT NOT NULL,
 topic_id BIGINT NOT NULL,
 PRIMARY KEY(revision_id,topic_id),
 KEY ix_topic_publication(topic_id,revision_id),
 CONSTRAINT fk_community_revision_topic_revision FOREIGN KEY(revision_id) REFERENCES content_revisions(id) ON DELETE CASCADE,
 CONSTRAINT fk_community_revision_topic_topic FOREIGN KEY(topic_id) REFERENCES community_topics(id)
);
