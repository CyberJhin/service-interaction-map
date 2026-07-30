# ADR 0004: File persistence for MVP

Status: Accepted for Stage 3

Catalog metadata, normalized graph JSON, diagnostics, aliases, and overrides
will be persisted under a configurable data directory. A database is deferred
until concurrent writes or query patterns justify it.
