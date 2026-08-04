ALTER TABLE saved_map
    ADD COLUMN visibility VARCHAR(16) NOT NULL DEFAULT 'PRIVATE'
        CHECK (visibility IN ('PRIVATE', 'SHARED'));

CREATE TABLE saved_map_membership (
    saved_map_id VARCHAR(41) NOT NULL REFERENCES saved_map(id) ON DELETE CASCADE,
    user_id VARCHAR(41) NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    role VARCHAR(16) NOT NULL CHECK (role IN ('VIEWER', 'EDITOR', 'OWNER')),
    granted_by_id VARCHAR(41) REFERENCES app_user(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (saved_map_id, user_id)
);

CREATE INDEX idx_saved_map_membership_user ON saved_map_membership(user_id, saved_map_id);
CREATE INDEX idx_saved_map_membership_map_role ON saved_map_membership(saved_map_id, role);
CREATE INDEX idx_saved_map_catalog_visibility ON saved_map(catalog_id, visibility, updated_at DESC);

INSERT INTO saved_map_membership
    (saved_map_id, user_id, role, granted_by_id, created_at, updated_at)
SELECT id, owner_id, 'OWNER', owner_id, created_at, updated_at
FROM saved_map
WHERE owner_id IS NOT NULL
ON CONFLICT (saved_map_id, user_id) DO NOTHING;
