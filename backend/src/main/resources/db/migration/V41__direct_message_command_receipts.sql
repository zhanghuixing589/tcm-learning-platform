-- A client message ID identifies a message, not an HTTP operation.
CREATE TABLE dm_command_receipts (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 actor_id BIGINT NOT NULL,
 operation VARCHAR(12) NOT NULL,
 request_key VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 request_hash BINARY(32) NOT NULL,
 conversation_id BIGINT NOT NULL,
 message_id BIGINT NULL,
 created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 UNIQUE KEY uk_dm_command (actor_id,operation,request_key),
 CONSTRAINT fk_dm_command_member FOREIGN KEY (conversation_id,actor_id)
   REFERENCES dm_participants(conversation_id,user_id),
 CONSTRAINT fk_dm_command_message FOREIGN KEY (conversation_id,message_id,actor_id)
   REFERENCES dm_messages(conversation_id,id,sender_id),
 CONSTRAINT ck_dm_command CHECK (
   CHAR_LENGTH(request_key) BETWEEN 8 AND 128 AND
   ((operation='OPEN' AND message_id IS NULL) OR (operation='SEND' AND message_id IS NOT NULL)))
) ENGINE=InnoDB;
