CREATE TABLE integration_review_coverage (
    id VARCHAR(64) PRIMARY KEY,
    catalog_id VARCHAR(44) NOT NULL REFERENCES catalog(id) ON DELETE CASCADE,
    from_revision_id VARCHAR(45) NOT NULL REFERENCES catalog_revision(id) ON DELETE CASCADE,
    to_revision_id VARCHAR(45) NOT NULL REFERENCES catalog_revision(id) ON DELETE CASCADE,
    integration_identity TEXT NOT NULL,
    coverage_status VARCHAR(24) NOT NULL CHECK (coverage_status IN ('UNASSESSED', 'MANUAL', 'AUTOMATED', 'NOT_APPLICABLE')),
    reference TEXT,
    note TEXT,
    assessed_by_id VARCHAR(41) REFERENCES app_user(id) ON DELETE SET NULL,
    assessed_by_name VARCHAR(255) NOT NULL,
    assessed_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 1 CHECK (version >= 1),
    CONSTRAINT uq_integration_review_coverage UNIQUE (catalog_id, from_revision_id, to_revision_id, integration_identity)
);

CREATE TABLE integration_review_coverage_history (
    history_id BIGSERIAL PRIMARY KEY,
    coverage_id VARCHAR(64) NOT NULL,
    catalog_id VARCHAR(44) NOT NULL REFERENCES catalog(id) ON DELETE CASCADE,
    from_revision_id VARCHAR(45) NOT NULL,
    to_revision_id VARCHAR(45) NOT NULL,
    integration_identity TEXT NOT NULL,
    coverage_status VARCHAR(24) NOT NULL,
    reference TEXT,
    note TEXT,
    assessed_by_id VARCHAR(41) REFERENCES app_user(id) ON DELETE SET NULL,
    assessed_by_name VARCHAR(255) NOT NULL,
    assessed_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL
);

CREATE INDEX idx_integration_coverage_review ON integration_review_coverage(catalog_id, from_revision_id, to_revision_id);
CREATE INDEX idx_integration_coverage_history ON integration_review_coverage_history(coverage_id, version DESC);
