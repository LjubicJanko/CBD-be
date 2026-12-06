-- One-time data fixes that used to run on every startup in TenantDataMigration (removed).
-- All statements are idempotent, so this is a no-op on databases where that class already ran.

-- Default tenant. Every pre-multi-tenancy row is backfilled onto it below.
INSERT INTO tenant (id, name, slug, active, created_at, updated_at)
SELECT 1, 'CBD', 'cbd', true, NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM tenant WHERE id = 1);

-- Rows created before multi-tenancy have no tenant.
UPDATE order_record SET tenant_id = 1 WHERE tenant_id IS NULL;
UPDATE banner       SET tenant_id = 1 WHERE tenant_id IS NULL;
UPDATE users        SET tenant_id = 1 WHERE tenant_id IS NULL AND superadmin = false;

-- Seed the CBD tenant's social link with the previously-hardcoded footer value.
-- Only fills when unset, so superadmin edits are preserved.
UPDATE tenant
SET social_link_type = 'INSTAGRAM',
    social_link_url = 'https://www.instagram.com/cbd_sportswear',
    social_link_display_text = 'cbd_sportswear'
WHERE slug = 'cbd' AND social_link_type IS NULL;

-- The 'admin' role was renamed to 'company_admin'.
UPDATE role SET name = 'company_admin' WHERE name = 'admin';

-- Tenants that predate per-tenant feature flags get the full set, because before feature
-- gating every module was reachable. New tenants are always created with an explicit set.
UPDATE tenant SET features = 'orders,order-extension,banners,attendance,reports'
WHERE features IS NULL;
