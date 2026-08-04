CREATE TABLE catalog (
    id VARCHAR(44) PRIMARY KEY,
    name VARCHAR(255),
    status VARCHAR(32) NOT NULL,
    progress INTEGER NOT NULL CHECK (progress BETWEEN 0 AND 100),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    current_revision_id VARCHAR(45),
    current_revision_number INTEGER NOT NULL DEFAULT 1,
    source_hash CHAR(64),
    summary JSONB,
    failure_code VARCHAR(100),
    failure_detail TEXT,
    snapshot JSONB NOT NULL
);

CREATE TABLE catalog_revision (
    id VARCHAR(45) PRIMARY KEY,
    catalog_id VARCHAR(44) NOT NULL REFERENCES catalog(id) ON DELETE CASCADE,
    revision_number INTEGER NOT NULL,
    source_hash CHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    summary JSONB NOT NULL,
    source_storage_key TEXT NOT NULL,
    snapshot JSONB NOT NULL,
    CONSTRAINT uq_catalog_revision_number UNIQUE (catalog_id, revision_number),
    CONSTRAINT uq_catalog_revision_hash UNIQUE (catalog_id, source_hash)
);

ALTER TABLE catalog
    ADD CONSTRAINT fk_catalog_current_revision
    FOREIGN KEY (current_revision_id) REFERENCES catalog_revision(id)
    DEFERRABLE INITIALLY DEFERRED;

CREATE TABLE catalog_service (
    revision_id VARCHAR(45) NOT NULL REFERENCES catalog_revision(id) ON DELETE CASCADE,
    service_id TEXT NOT NULL,
    display_name TEXT NOT NULL,
    source_file TEXT,
    resolved BOOLEAN NOT NULL,
    payload JSONB NOT NULL,
    PRIMARY KEY (revision_id, service_id)
);

CREATE TABLE catalog_relation (
    revision_id VARCHAR(45) NOT NULL REFERENCES catalog_revision(id) ON DELETE CASCADE,
    relation_id TEXT NOT NULL,
    source_service_id TEXT NOT NULL,
    target_service_id TEXT NOT NULL,
    protocols TEXT[] NOT NULL,
    confidence VARCHAR(16) NOT NULL,
    payload JSONB NOT NULL,
    PRIMARY KEY (revision_id, relation_id)
);

CREATE TABLE saved_map (
    id VARCHAR(41) PRIMARY KEY,
    catalog_id VARCHAR(44) NOT NULL REFERENCES catalog(id) ON DELETE CASCADE,
    catalog_revision_id VARCHAR(45) REFERENCES catalog_revision(id),
    name VARCHAR(255) NOT NULL,
    description TEXT,
    state JSONB NOT NULL,
    node_count INTEGER NOT NULL CHECK (node_count >= 0),
    edge_count INTEGER NOT NULL CHECK (edge_count >= 0),
    version BIGINT NOT NULL CHECK (version >= 1),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE legacy_migration (
    catalog_id VARCHAR(44) PRIMARY KEY REFERENCES catalog(id) ON DELETE CASCADE,
    source_path TEXT NOT NULL,
    migrated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_catalog_updated_at ON catalog(updated_at DESC);
CREATE INDEX idx_catalog_revision_catalog_created ON catalog_revision(catalog_id, created_at DESC);
CREATE INDEX idx_catalog_service_name ON catalog_service(revision_id, lower(display_name));
CREATE INDEX idx_catalog_relation_source ON catalog_relation(revision_id, source_service_id);
CREATE INDEX idx_catalog_relation_target ON catalog_relation(revision_id, target_service_id);
CREATE INDEX idx_catalog_relation_protocols ON catalog_relation USING GIN(protocols);
CREATE INDEX idx_saved_map_catalog_updated ON saved_map(catalog_id, updated_at DESC);
CREATE INDEX idx_saved_map_revision ON saved_map(catalog_revision_id);
