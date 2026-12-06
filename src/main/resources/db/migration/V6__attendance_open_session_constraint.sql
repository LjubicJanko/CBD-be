-- Structural setup for attendance_sessions that Hibernate cannot express, formerly done on every
-- startup by AttendanceSchemaInitializer (removed). Guarded, so it is a no-op where that class
-- already ran and on databases created from the V1 baseline. Requires MySQL 8.0.13+.

-- "At most one open session per user per tenant": open_user_id is non-null only while the session
-- is open, and a unique index on (tenant_id, open_user_id) enforces the rule (MySQL's substitute
-- for a partial unique index). Check-in's findOpenForUser pre-check is not race-safe, so this
-- index is the real guarantee.
SET @missing = (
    SELECT COUNT(*) = 0 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'attendance_sessions' AND column_name = 'open_user_id'
);
SET @ddl = IF(@missing,
    'ALTER TABLE attendance_sessions ADD COLUMN open_user_id INT AS (CASE WHEN check_out_at IS NULL THEN user_id END) STORED',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @missing = (
    SELECT COUNT(*) = 0 FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'attendance_sessions' AND index_name = 'uq_attendance_open_session'
);
SET @ddl = IF(@missing,
    'ALTER TABLE attendance_sessions ADD UNIQUE KEY uq_attendance_open_session (tenant_id, open_user_id)',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- QR check-ins collect no GPS, so the check-in coordinates must be nullable.
SET @not_null = (
    SELECT COUNT(*) > 0 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'attendance_sessions' AND column_name = 'check_in_lat' AND is_nullable = 'NO'
);
SET @ddl = IF(@not_null, 'ALTER TABLE attendance_sessions MODIFY COLUMN check_in_lat DECIMAL(9,6) NULL', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @not_null = (
    SELECT COUNT(*) > 0 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'attendance_sessions' AND column_name = 'check_in_lng' AND is_nullable = 'NO'
);
SET @ddl = IF(@not_null, 'ALTER TABLE attendance_sessions MODIFY COLUMN check_in_lng DECIMAL(9,6) NULL', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @not_null = (
    SELECT COUNT(*) > 0 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'attendance_sessions' AND column_name = 'check_in_accuracy_m' AND is_nullable = 'NO'
);
SET @ddl = IF(@not_null, 'ALTER TABLE attendance_sessions MODIFY COLUMN check_in_accuracy_m INT NULL', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
