CREATE TABLE openapi_profile (
    id VARCHAR(32) PRIMARY KEY,
    display_name VARCHAR(100) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    prefix_match VARCHAR(100) NOT NULL DEFAULT 'ch-',
    max_parallel_requests INTEGER NOT NULL DEFAULT 8 CHECK (max_parallel_requests BETWEEN 1 AND 32),
    connect_timeout_ms INTEGER NOT NULL DEFAULT 2000 CHECK (connect_timeout_ms BETWEEN 100 AND 60000),
    read_timeout_ms INTEGER NOT NULL DEFAULT 10000 CHECK (read_timeout_ms BETWEEN 100 AND 120000),
    max_document_bytes BIGINT NOT NULL DEFAULT 10485760 CHECK (max_document_bytes BETWEEN 1024 AND 52428800),
    max_retries INTEGER NOT NULL DEFAULT 1 CHECK (max_retries BETWEEN 0 AND 5),
    allowed_hosts TEXT[] NOT NULL DEFAULT '{}',
    version BIGINT NOT NULL DEFAULT 1 CHECK (version >= 1),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by_id VARCHAR(41) REFERENCES app_user(id) ON DELETE SET NULL
);

CREATE TABLE openapi_source (
    id VARCHAR(48) PRIMARY KEY,
    profile_id VARCHAR(32) NOT NULL REFERENCES openapi_profile(id) ON DELETE CASCADE,
    display_name VARCHAR(100) NOT NULL,
    source_kind VARCHAR(32) NOT NULL CHECK (source_kind IN ('COMMON_GATEWAY', 'INDIVIDUAL_HOST')),
    url_template TEXT NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_openapi_source_kind UNIQUE (profile_id, source_kind),
    CONSTRAINT chk_openapi_source_template CHECK (position('{serviceId}' in url_template) > 0)
);

CREATE TABLE openapi_routing_rule (
    profile_id VARCHAR(32) NOT NULL REFERENCES openapi_profile(id) ON DELETE CASCADE,
    rule_group VARCHAR(16) NOT NULL CHECK (rule_group IN ('PREFIX', 'DEFAULT')),
    source_id VARCHAR(48) NOT NULL REFERENCES openapi_source(id) ON DELETE CASCADE,
    priority INTEGER NOT NULL CHECK (priority BETWEEN 1 AND 32),
    PRIMARY KEY (profile_id, rule_group, source_id),
    CONSTRAINT uq_openapi_routing_priority UNIQUE (profile_id, rule_group, priority)
);

CREATE TABLE openapi_document (
    document_hash CHAR(64) PRIMARY KEY,
    storage_key TEXT NOT NULL UNIQUE,
    specification_version VARCHAR(32) NOT NULL,
    original_content_type VARCHAR(255),
    compressed_size_bytes BIGINT NOT NULL CHECK (compressed_size_bytes >= 0),
    uncompressed_size_bytes BIGINT NOT NULL CHECK (uncompressed_size_bytes >= 0),
    created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE openapi_collection (
    id VARCHAR(48) PRIMARY KEY,
    catalog_id VARCHAR(44) NOT NULL REFERENCES catalog(id) ON DELETE CASCADE,
    catalog_revision_id VARCHAR(45) NOT NULL REFERENCES catalog_revision(id) ON DELETE CASCADE,
    collection_number INTEGER NOT NULL CHECK (collection_number >= 1),
    status VARCHAR(24) NOT NULL CHECK (status IN ('QUEUED', 'RUNNING', 'COMPLETED', 'COMPLETED_WITH_ERRORS', 'CANCEL_REQUESTED', 'CANCELLED', 'FAILED')),
    trigger_type VARCHAR(24) NOT NULL CHECK (trigger_type IN ('CATALOG_IMPORT', 'MANUAL', 'RETRY_ERRORS')),
    requested_by_id VARCHAR(41) REFERENCES app_user(id) ON DELETE SET NULL,
    requested_by_name VARCHAR(255) NOT NULL,
    settings_snapshot JSONB NOT NULL,
    service_total INTEGER NOT NULL DEFAULT 0 CHECK (service_total >= 0),
    service_processed INTEGER NOT NULL DEFAULT 0 CHECK (service_processed >= 0),
    service_success INTEGER NOT NULL DEFAULT 0 CHECK (service_success >= 0),
    service_missing INTEGER NOT NULL DEFAULT 0 CHECK (service_missing >= 0),
    service_auth_error INTEGER NOT NULL DEFAULT 0 CHECK (service_auth_error >= 0),
    service_unavailable INTEGER NOT NULL DEFAULT 0 CHECK (service_unavailable >= 0),
    service_invalid INTEGER NOT NULL DEFAULT 0 CHECK (service_invalid >= 0),
    created_at TIMESTAMPTZ NOT NULL,
    started_at TIMESTAMPTZ,
    finished_at TIMESTAMPTZ,
    failure_detail TEXT,
    CONSTRAINT uq_openapi_collection_number UNIQUE (catalog_id, catalog_revision_id, collection_number)
);

CREATE TABLE openapi_service_result (
    id VARCHAR(48) PRIMARY KEY,
    collection_id VARCHAR(48) NOT NULL REFERENCES openapi_collection(id) ON DELETE CASCADE,
    service_id TEXT NOT NULL,
    status VARCHAR(24) NOT NULL CHECK (status IN ('QUEUED', 'RUNNING', 'SUCCESS', 'NOT_FOUND', 'AUTH_ERROR', 'UNAVAILABLE', 'INVALID_DOCUMENT', 'CANCELLED', 'FAILED')),
    attempts JSONB NOT NULL DEFAULT '[]'::jsonb,
    used_source_id VARCHAR(48),
    used_source_kind VARCHAR(32),
    document_hash CHAR(64) REFERENCES openapi_document(document_hash),
    error_code VARCHAR(100),
    error_detail TEXT,
    operation_count INTEGER NOT NULL DEFAULT 0 CHECK (operation_count >= 0),
    schema_count INTEGER NOT NULL DEFAULT 0 CHECK (schema_count >= 0),
    started_at TIMESTAMPTZ,
    finished_at TIMESTAMPTZ,
    document_received_at TIMESTAMPTZ,
    CONSTRAINT uq_openapi_service_result UNIQUE (collection_id, service_id)
);

CREATE TABLE openapi_service_strategy (
    profile_id VARCHAR(32) NOT NULL REFERENCES openapi_profile(id) ON DELETE CASCADE,
    service_id TEXT NOT NULL,
    source_id VARCHAR(48) REFERENCES openapi_source(id) ON DELETE SET NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (profile_id, service_id)
);

CREATE TABLE openapi_operation (
    id VARCHAR(48) PRIMARY KEY,
    document_hash CHAR(64) NOT NULL REFERENCES openapi_document(document_hash) ON DELETE CASCADE,
    http_method VARCHAR(10) NOT NULL,
    path TEXT NOT NULL,
    normalized_path TEXT NOT NULL,
    operation_id TEXT,
    summary TEXT,
    description TEXT,
    deprecated BOOLEAN NOT NULL DEFAULT FALSE,
    parameters JSONB NOT NULL DEFAULT '[]'::jsonb,
    request_body JSONB,
    responses JSONB NOT NULL DEFAULT '{}'::jsonb,
    CONSTRAINT uq_openapi_operation UNIQUE (document_hash, http_method, path)
);

CREATE TABLE openapi_schema (
    document_hash CHAR(64) NOT NULL REFERENCES openapi_document(document_hash) ON DELETE CASCADE,
    schema_name TEXT NOT NULL,
    schema JSONB NOT NULL,
    PRIMARY KEY (document_hash, schema_name)
);

CREATE TABLE openapi_relation_match (
    id VARCHAR(48) PRIMARY KEY,
    collection_id VARCHAR(48) NOT NULL REFERENCES openapi_collection(id) ON DELETE CASCADE,
    catalog_revision_id VARCHAR(45) NOT NULL REFERENCES catalog_revision(id) ON DELETE CASCADE,
    relation_id TEXT NOT NULL,
    rest_detail_key TEXT NOT NULL,
    target_service_id TEXT NOT NULL,
    raw_path TEXT NOT NULL,
    normalized_path TEXT NOT NULL,
    match_status VARCHAR(32) NOT NULL CHECK (match_status IN ('MATCHED', 'AMBIGUOUS_HTTP_METHOD', 'PATH_NOT_FOUND', 'DOCUMENT_UNAVAILABLE', 'MANUALLY_RESOLVED')),
    candidate_operation_ids TEXT[] NOT NULL DEFAULT '{}',
    selected_operation_id VARCHAR(48) REFERENCES openapi_operation(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_openapi_relation_match UNIQUE (collection_id, relation_id, rest_detail_key)
);

CREATE TABLE openapi_operation_override (
    catalog_revision_id VARCHAR(45) NOT NULL REFERENCES catalog_revision(id) ON DELETE CASCADE,
    collection_id VARCHAR(48) NOT NULL REFERENCES openapi_collection(id) ON DELETE CASCADE,
    relation_id TEXT NOT NULL,
    rest_detail_key TEXT NOT NULL,
    selected_operation_id VARCHAR(48) NOT NULL REFERENCES openapi_operation(id),
    updated_by_id VARCHAR(41) REFERENCES app_user(id) ON DELETE SET NULL,
    updated_by_name VARCHAR(255) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (catalog_revision_id, collection_id, relation_id, rest_detail_key)
);

CREATE TABLE openapi_audit_event (
    id VARCHAR(48) PRIMARY KEY,
    action VARCHAR(40) NOT NULL,
    profile_id VARCHAR(32),
    collection_id VARCHAR(48) REFERENCES openapi_collection(id) ON DELETE SET NULL,
    catalog_id VARCHAR(44) REFERENCES catalog(id) ON DELETE SET NULL,
    actor_id VARCHAR(41) REFERENCES app_user(id) ON DELETE SET NULL,
    actor_name VARCHAR(255) NOT NULL,
    details JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_openapi_collection_revision_created ON openapi_collection(catalog_revision_id, created_at DESC);
CREATE INDEX idx_openapi_collection_status ON openapi_collection(status, created_at);
CREATE INDEX idx_openapi_service_result_collection_status ON openapi_service_result(collection_id, status, service_id);
CREATE INDEX idx_openapi_service_result_document ON openapi_service_result(document_hash);
CREATE INDEX idx_openapi_operation_lookup ON openapi_operation(document_hash, normalized_path, http_method);
CREATE INDEX idx_openapi_relation_match_relation ON openapi_relation_match(catalog_revision_id, relation_id, collection_id);
CREATE INDEX idx_openapi_audit_created ON openapi_audit_event(created_at DESC);

INSERT INTO openapi_profile
    (id, display_name, active, prefix_match, max_parallel_requests, connect_timeout_ms,
     read_timeout_ms, max_document_bytes, max_retries, allowed_hosts, version, created_at, updated_at)
VALUES
    ('dev', 'DEV', TRUE, 'ch-', 8, 2000, 10000, 10485760, 1,
     ARRAY['host1', '*.dev.company.local'], 1, now(), now());

INSERT INTO openapi_source
    (id, profile_id, display_name, source_kind, url_template, enabled, created_at, updated_at)
VALUES
    ('common-gateway', 'dev', 'Общий gateway', 'COMMON_GATEWAY',
     'http://host1/api/v1/{serviceId}/v3/api-docs', TRUE, now(), now()),
    ('individual-host', 'dev', 'Индивидуальный host', 'INDIVIDUAL_HOST',
     'http://{serviceId}.dev.company.local/{serviceId}/v3/api-docs', TRUE, now(), now());

INSERT INTO openapi_routing_rule (profile_id, rule_group, source_id, priority)
VALUES
    ('dev', 'PREFIX', 'individual-host', 1),
    ('dev', 'PREFIX', 'common-gateway', 2),
    ('dev', 'DEFAULT', 'common-gateway', 1),
    ('dev', 'DEFAULT', 'individual-host', 2);
