CREATE TABLE catalog_membership (
    catalog_id VARCHAR(44) NOT NULL REFERENCES catalog(id) ON DELETE CASCADE,
    user_id VARCHAR(41) NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    role VARCHAR(16) NOT NULL CHECK (role IN ('VIEWER', 'EDITOR', 'OWNER')),
    granted_by_id VARCHAR(41) REFERENCES app_user(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (catalog_id, user_id)
);

CREATE INDEX idx_catalog_membership_user ON catalog_membership(user_id, catalog_id);
CREATE INDEX idx_catalog_membership_catalog_role ON catalog_membership(catalog_id, role);

-- Installations upgraded from V2 already have catalogs and an administrator.
-- Preserve access by assigning every legacy catalog to the earliest admin.
INSERT INTO catalog_membership
    (catalog_id, user_id, role, granted_by_id, created_at, updated_at)
SELECT c.id, u.id, 'OWNER', u.id, now(), now()
FROM catalog c
CROSS JOIN LATERAL (
    SELECT id
    FROM app_user
    WHERE role = 'ADMIN'
    ORDER BY created_at, id
    LIMIT 1
) u;
