-- QR check-in columns on work_locations, formerly applied on every startup by
-- WorkLocationSchemaInitializer (removed). Guarded, so it is a no-op where that class already ran
-- and on databases created from the V1 baseline.

-- check_in_method: add nullable, backfill, then tighten to NOT NULL (adding a NOT NULL column with
-- no default to a populated table fails under strict mode).
SET @missing = (
    SELECT COUNT(*) = 0 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'work_locations' AND column_name = 'check_in_method'
);
SET @ddl = IF(@missing, 'ALTER TABLE work_locations ADD COLUMN check_in_method VARCHAR(20) NULL', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

UPDATE work_locations SET check_in_method = 'GEOFENCE' WHERE check_in_method IS NULL;

SET @nullable = (
    SELECT COUNT(*) > 0 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'work_locations' AND column_name = 'check_in_method' AND is_nullable = 'YES'
);
SET @ddl = IF(@nullable, 'ALTER TABLE work_locations MODIFY COLUMN check_in_method VARCHAR(20) NOT NULL', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @missing = (
    SELECT COUNT(*) = 0 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'work_locations' AND column_name = 'qr_token'
);
SET @ddl = IF(@missing, 'ALTER TABLE work_locations ADD COLUMN qr_token VARCHAR(32) NULL', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @missing = (
    SELECT COUNT(*) = 0 FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'work_locations' AND index_name = 'uq_work_locations_qr_token'
);
SET @ddl = IF(@missing, 'ALTER TABLE work_locations ADD UNIQUE KEY uq_work_locations_qr_token (qr_token)', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- lat/lng/radius_m are only required for GEOFENCE locations; QR locations leave them null.
SET @not_null = (
    SELECT COUNT(*) > 0 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'work_locations' AND column_name = 'lat' AND is_nullable = 'NO'
);
SET @ddl = IF(@not_null, 'ALTER TABLE work_locations MODIFY COLUMN lat DECIMAL(9,6) NULL', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @not_null = (
    SELECT COUNT(*) > 0 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'work_locations' AND column_name = 'lng' AND is_nullable = 'NO'
);
SET @ddl = IF(@not_null, 'ALTER TABLE work_locations MODIFY COLUMN lng DECIMAL(9,6) NULL', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @not_null = (
    SELECT COUNT(*) > 0 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'work_locations' AND column_name = 'radius_m' AND is_nullable = 'NO'
);
SET @ddl = IF(@not_null, 'ALTER TABLE work_locations MODIFY COLUMN radius_m INT NULL', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
