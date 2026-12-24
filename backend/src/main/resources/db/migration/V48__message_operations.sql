CREATE TABLE message_ops_versions (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, family VARCHAR(32) NOT NULL, author BIGINT NOT NULL,
 payload JSON NOT NULL, state VARCHAR(20) NOT NULL, revision INT NOT NULL DEFAULT 1,
 previous_id BIGINT, correction BIGINT, reviewer BIGINT, publisher BIGINT,
 due DATETIME(3), expires DATETIME(3), published DATETIME(3), created DATETIME(3) DEFAULT CURRENT_TIMESTAMP(3),
 FOREIGN KEY(author) REFERENCES sys_users(id), FOREIGN KEY(previous_id) REFERENCES message_ops_versions(id),
 FOREIGN KEY(correction) REFERENCES message_ops_versions(id), CHECK(reviewer<>author),
 INDEX(family,state,due), INDEX(family,id)
) AUTO_INCREMENT=1000000;
CREATE TABLE message_delivery_targets (
 version_id BIGINT NOT NULL, recipient BIGINT NOT NULL, batch_no BIGINT NOT NULL,
 state VARCHAR(16) NOT NULL DEFAULT 'PENDING', attempts INT NOT NULL DEFAULT 0,
 retry_at DATETIME(3), error_code VARCHAR(48), created DATETIME(3) DEFAULT CURRENT_TIMESTAMP(3), delivered DATETIME(3),
 PRIMARY KEY(version_id,recipient), FOREIGN KEY(version_id) REFERENCES message_ops_versions(id),
 FOREIGN KEY(recipient) REFERENCES sys_users(id), INDEX(state,retry_at,version_id)
);
CREATE TABLE message_ops_audit (
 id BIGINT PRIMARY KEY AUTO_INCREMENT, actor BIGINT NOT NULL, command_key VARBINARY(128) NOT NULL,
 fingerprint CHAR(64) NOT NULL, action VARCHAR(40) NOT NULL, version_id BIGINT,
 reason VARCHAR(300), result VARCHAR(32), created DATETIME(3) DEFAULT CURRENT_TIMESTAMP(3),
 UNIQUE(actor,command_key), FOREIGN KEY(version_id) REFERENCES message_ops_versions(id)
);
INSERT INTO sys_role_permissions(role_id,permission_id)
 SELECT r.id,p.id FROM sys_roles r JOIN sys_permissions p ON p.code IN
 ('notification:manage','notification:review','notification:publish','notification:template:manage',
 'notification:delivery:manage','message:risk-policy:manage','message:statistics:read')
 WHERE r.code='ADMIN';
