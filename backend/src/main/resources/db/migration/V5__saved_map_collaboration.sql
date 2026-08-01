CREATE TABLE saved_map_version (
    saved_map_id VARCHAR(41) NOT NULL REFERENCES saved_map(id) ON DELETE CASCADE,
    version BIGINT NOT NULL CHECK (version >= 1),
    catalog_revision_id VARCHAR(45) REFERENCES catalog_revision(id) ON DELETE SET NULL,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    state JSONB NOT NULL,
    node_count INTEGER NOT NULL CHECK (node_count >= 0),
    edge_count INTEGER NOT NULL CHECK (edge_count >= 0),
    visibility VARCHAR(16) NOT NULL CHECK (visibility IN ('PRIVATE', 'SHARED')),
    change_type VARCHAR(24) NOT NULL,
    change_summary TEXT NOT NULL,
    actor_id VARCHAR(41) REFERENCES app_user(id) ON DELETE SET NULL,
    actor_name VARCHAR(255) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (saved_map_id, version)
);

CREATE TABLE saved_map_audit_event (
    id VARCHAR(42) PRIMARY KEY,
    catalog_id VARCHAR(44) NOT NULL REFERENCES catalog(id) ON DELETE CASCADE,
    saved_map_id VARCHAR(41) NOT NULL,
    saved_map_name VARCHAR(255) NOT NULL,
    action VARCHAR(32) NOT NULL,
    map_version BIGINT,
    actor_id VARCHAR(41) REFERENCES app_user(id) ON DELETE SET NULL,
    actor_name VARCHAR(255) NOT NULL,
    details JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE user_notification (
    id VARCHAR(42) PRIMARY KEY,
    user_id VARCHAR(41) NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    catalog_id VARCHAR(44) NOT NULL REFERENCES catalog(id) ON DELETE CASCADE,
    saved_map_id VARCHAR(41) NOT NULL,
    event_id VARCHAR(42) NOT NULL REFERENCES saved_map_audit_event(id) ON DELETE CASCADE,
    type VARCHAR(32) NOT NULL,
    title VARCHAR(255) NOT NULL,
    message TEXT NOT NULL,
    read_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_user_notification_event UNIQUE (user_id, event_id)
);

CREATE INDEX idx_saved_map_version_history ON saved_map_version(saved_map_id, version DESC);
CREATE INDEX idx_saved_map_audit_history ON saved_map_audit_event(saved_map_id, created_at DESC);
CREATE INDEX idx_user_notification_inbox ON user_notification(user_id, read_at, created_at DESC);

INSERT INTO saved_map_version
    (saved_map_id, version, catalog_revision_id, name, description, state, node_count,
     edge_count, visibility, change_type, change_summary, actor_id, actor_name, created_at)
SELECT sm.id, sm.version, sm.catalog_revision_id, sm.name, sm.description, sm.state,
       sm.node_count, sm.edge_count, sm.visibility, 'IMPORTED',
       'Начальная точка истории после обновления приложения', sm.updated_by_id,
       COALESCE(updater.display_name, owner.display_name, 'Система'), sm.updated_at
FROM saved_map sm
LEFT JOIN app_user updater ON updater.id = sm.updated_by_id
LEFT JOIN app_user owner ON owner.id = sm.owner_id;
