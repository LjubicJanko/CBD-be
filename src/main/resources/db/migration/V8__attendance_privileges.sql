-- Attendance privileges and their default grants, formerly back-filled on every startup by
-- AttendancePrivilegeMigration (removed). Idempotent: a no-op where that class already ran and on
-- databases created from the V1 baseline.
--
-- privilege.id has no AUTO_INCREMENT (Hibernate table sequence), so new rows take MAX(id)+1 and
-- privilege_seq is bumped past them at the end.

INSERT INTO privilege (id, name)
SELECT (SELECT COALESCE(MAX(id), 0) + 1 FROM privilege), 'attendance-check-in'
WHERE NOT EXISTS (SELECT 1 FROM privilege WHERE name = 'attendance-check-in');

INSERT INTO privilege (id, name)
SELECT (SELECT COALESCE(MAX(id), 0) + 1 FROM privilege), 'attendance-view-all'
WHERE NOT EXISTS (SELECT 1 FROM privilege WHERE name = 'attendance-view-all');

INSERT INTO privilege (id, name)
SELECT (SELECT COALESCE(MAX(id), 0) + 1 FROM privilege), 'attendance-edit'
WHERE NOT EXISTS (SELECT 1 FROM privilege WHERE name = 'attendance-edit');

INSERT INTO privilege (id, name)
SELECT (SELECT COALESCE(MAX(id), 0) + 1 FROM privilege), 'location-manage'
WHERE NOT EXISTS (SELECT 1 FROM privilege WHERE name = 'location-manage');

-- Default grants. Roles that don't exist are simply skipped by the join.
INSERT IGNORE INTO roles_privileges (role_id, privilege_id)
SELECT r.id, p.id
FROM role r
JOIN privilege p
JOIN (
    SELECT 'company_admin' AS role_name, 'attendance-check-in' AS privilege_name
    UNION ALL SELECT 'manager',       'attendance-check-in'
    UNION ALL SELECT 'manufacturer',  'attendance-check-in'
    UNION ALL SELECT 'company_admin', 'attendance-view-all'
    UNION ALL SELECT 'manager',       'attendance-view-all'
    UNION ALL SELECT 'company_admin', 'attendance-edit'
    UNION ALL SELECT 'company_admin', 'location-manage'
) g ON g.role_name = r.name AND g.privilege_name = p.name;

-- Keep Hibernate's privilege sequence ahead of MAX(id).
UPDATE privilege_seq SET next_val = (SELECT m FROM (SELECT COALESCE(MAX(id), 0) + 1 AS m FROM privilege) x)
WHERE next_val < (SELECT m FROM (SELECT COALESCE(MAX(id), 0) + 1 AS m FROM privilege) x);
