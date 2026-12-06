-- Add per-tenant text color tiers: primary/muted/subtle. Follow-up to
-- V2__add_tenant_theme_colors.sql (accent + background), same semantics.
--
-- All nullable, no default and no backfill: existing tenants stay NULL, which
-- the frontend reads as "use the built-in default palette". Values are 6-digit
-- uppercase hex strings (e.g. #D4FF00); the FE derives every other shade.
--
-- Already present on databases built by Hibernate ddl-auto=update and in the V1
-- baseline, so this is guarded (MySQL 8 has no IF NOT EXISTS for this DDL) and is a
-- no-op there. Kept as a versioned migration for history.

SET @col_exists = (
    SELECT COUNT(*) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'tenant' AND column_name = 'text_color'
);
SET @ddl = IF(@col_exists = 0,
    'ALTER TABLE tenant
        ADD COLUMN text_color        VARCHAR(7) NULL DEFAULT NULL,
        ADD COLUMN muted_text_color  VARCHAR(7) NULL DEFAULT NULL,
        ADD COLUMN subtle_text_color VARCHAR(7) NULL DEFAULT NULL',
    'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
