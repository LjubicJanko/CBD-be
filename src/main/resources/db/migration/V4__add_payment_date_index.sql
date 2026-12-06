-- Add an index on payment.payment_date for the payments report (date-range filter and sort).
--
-- Already present on databases built by Hibernate ddl-auto=update and in the V1
-- baseline, so this is guarded (MySQL 8 has no IF NOT EXISTS for this DDL) and is a
-- no-op there. Kept as a versioned migration for history.

SET @idx_exists = (
    SELECT COUNT(*) FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'payment' AND index_name = 'idx_payment_date'
);
SET @ddl = IF(@idx_exists = 0,
    'CREATE INDEX idx_payment_date ON payment (payment_date)',
    'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
