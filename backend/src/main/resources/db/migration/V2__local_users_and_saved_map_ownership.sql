CREATE TABLE app_user (
    id VARCHAR(41) PRIMARY KEY,
    username VARCHAR(64) NOT NULL,
    display_name VARCHAR(120) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    role VARCHAR(16) NOT NULL CHECK (role IN ('ADMIN', 'USER')),
    enabled BOOLEAN NOT NULL DEFAULT true,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_app_user_username UNIQUE (username)
);

ALTER TABLE saved_map
    ADD COLUMN owner_id VARCHAR(41),
    ADD COLUMN created_by_id VARCHAR(41),
    ADD COLUMN updated_by_id VARCHAR(41);

ALTER TABLE saved_map
    ADD CONSTRAINT fk_saved_map_owner FOREIGN KEY (owner_id) REFERENCES app_user(id) ON DELETE RESTRICT,
    ADD CONSTRAINT fk_saved_map_created_by FOREIGN KEY (created_by_id) REFERENCES app_user(id) ON DELETE RESTRICT,
    ADD CONSTRAINT fk_saved_map_updated_by FOREIGN KEY (updated_by_id) REFERENCES app_user(id) ON DELETE RESTRICT;

CREATE INDEX idx_app_user_enabled_username ON app_user(enabled, username);
CREATE INDEX idx_saved_map_owner_catalog_updated ON saved_map(owner_id, catalog_id, updated_at DESC);
