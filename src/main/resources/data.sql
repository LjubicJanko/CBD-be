-- Optional DEV seed: the default tenant plus dev/superadmin login users.
--
-- The schema and the reference data (roles, privileges, grants) come from the Flyway migrations
-- in db/migration, so this file only adds users. To seed a fresh local DB, start the app once
-- with spring.sql.init.mode=always (Flyway builds the schema first, then this runs).
-- Never run it against a shared or production database.

-- Insert default tenant
INSERT IGNORE INTO tenant (id, name, slug, active, created_at, updated_at) VALUES
(1, 'CBD', 'cbd', true, '2025-06-10 17:00:00', '2025-06-10 17:00:00');

-- Insert into users (tenant_id=1 for regular users, NULL for superadmin)
INSERT IGNORE INTO users (id, created_at, updated_at, username, full_name, password, superadmin, tenant_id) VALUES
(2, '2025-06-10 17:12:06.803000', '2025-06-10 17:12:06.803000', 'janko', 'Janko Ljubic', '$2a$10$32I8LTgojlnoubqi1thPaejOQELVtIujDfkY5VTlB./ddbmiixqqG', false, 1),
(1, '2025-06-10 17:10:14.479000', '2025-06-10 17:10:14.480000', 'milica', 'Milica Ljubic', '$2a$10$y7J.7LHt.M3sAJSfIbSjcOdyeg9LWtEI6a7PyvNPldJPx7bTyW2H.', false, 1),
(3, '2025-06-10 17:00:00', '2025-06-10 17:00:00', 'superadmin', 'Platform Admin', '$2a$10$32I8LTgojlnoubqi1thPaejOQELVtIujDfkY5VTlB./ddbmiixqqG', true, NULL);

-- Insert into users_roles
INSERT IGNORE INTO users_roles (user_id, role_id) VALUES
(1, 2),
(2, 1);
