-- In-app order change notifications and per-user, per-type opt-outs.
-- New tables only, so this runs unchanged on empty databases and on those baselined at V1.
-- Column types match the entities (Notification, NotificationPreference): users.id is INT,
-- tenant.id and order_record.id are BIGINT. order_id has no FK on purpose (orders are soft-deleted).

CREATE TABLE notification (
  id BIGINT NOT NULL AUTO_INCREMENT,
  tenant_id BIGINT NOT NULL,
  user_id INT NOT NULL,
  type VARCHAR(40) NOT NULL,
  order_id BIGINT NOT NULL,
  order_name VARCHAR(255) NULL,
  history_id BIGINT NULL,
  actor_type VARCHAR(16) NOT NULL,
  actor_name VARCHAR(255) NULL,
  from_status VARCHAR(32) NULL,
  to_status VARCHAR(32) NULL,
  from_execution_status VARCHAR(32) NULL,
  execution_status VARCHAR(32) NULL,
  read_at DATETIME(6) NULL,
  created_at DATETIME(6) NOT NULL,
  PRIMARY KEY (id),
  KEY idx_notification_user_read_created (user_id, read_at, created_at),
  KEY idx_notification_created (created_at),
  CONSTRAINT fk_notification_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id),
  CONSTRAINT fk_notification_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE notification_preference (
  user_id INT NOT NULL,
  type VARCHAR(40) NOT NULL,
  enabled BIT(1) NOT NULL,
  PRIMARY KEY (user_id, type),
  CONSTRAINT fk_notification_preference_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
