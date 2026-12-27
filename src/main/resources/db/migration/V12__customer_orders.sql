ALTER TABLE order_record
  ADD COLUMN customer_order BIT(1) NOT NULL DEFAULT b'0';

CREATE TABLE custom_order (
  id BIGINT NOT NULL AUTO_INCREMENT,
  order_id BIGINT NOT NULL,
  sport VARCHAR(16) NOT NULL,
  item_type VARCHAR(16) NOT NULL,
  design_type VARCHAR(16) NOT NULL,
  design_brief VARCHAR(2000) NULL,
  print_team_name BIT(1) NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uq_custom_order_order (order_id),
  CONSTRAINT fk_custom_order_order FOREIGN KEY (order_id) REFERENCES order_record (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE custom_order_design (
  id BIGINT NOT NULL AUTO_INCREMENT,
  custom_order_id BIGINT NOT NULL,
  variant VARCHAR(16) NOT NULL,
  kit_role VARCHAR(16) NOT NULL,
  template_key VARCHAR(50) NULL,
  template_name VARCHAR(100) NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uq_custom_order_design (custom_order_id, variant, kit_role),
  CONSTRAINT fk_custom_order_design_order FOREIGN KEY (custom_order_id) REFERENCES custom_order (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE custom_order_line (
  id BIGINT NOT NULL AUTO_INCREMENT,
  design_id BIGINT NOT NULL,
  size VARCHAR(8) NOT NULL,
  quantity INT NOT NULL,
  player_name VARCHAR(20) NULL,
  number VARCHAR(2) NULL,
  PRIMARY KEY (id),
  KEY idx_custom_order_line_design (design_id),
  CONSTRAINT fk_custom_order_line_design FOREIGN KEY (design_id) REFERENCES custom_order_design (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE custom_order_file (
  id BIGINT NOT NULL AUTO_INCREMENT,
  order_id BIGINT NOT NULL,
  kind VARCHAR(16) NOT NULL,
  content_type VARCHAR(64) NOT NULL,
  size_bytes INT NOT NULL,
  bytes LONGBLOB NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uq_custom_order_file (order_id, kind),
  CONSTRAINT fk_custom_order_file_order FOREIGN KEY (order_id) REFERENCES order_record (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
