# ADR 0013: centralized OpenAPI contract snapshots

## Status

Accepted for the OpenAPI contracts feature branch.

## Decision

OpenAPI documents are collected centrally by the backend from administrator-owned
URL templates. A global profile defines source priority, the case-insensitive
special service prefix, timeouts, retries, concurrency, document size and host
allowlist. Every catalog version starts collection asynchronously in production.
Graph construction never waits for or directly calls a remote service.

Each collection is an immutable snapshot of its profile, actor, service results,
attempt diagnostics and parsed contracts. Raw documents are compressed in the
persistent file volume and deduplicated by SHA-256. PostgreSQL stores snapshot
metadata, operations, schemas, relation matches, manual method overrides and audit
events. The latest completed snapshot is selected by default for its catalog
version.

REST calls are matched inside the target service document by normalized path.
When the YAML does not provide a method, a path with one operation is safe to
select automatically; multiple methods remain `AMBIGUOUS_HTTP_METHOD`. Editors can
store an explicit operation override scoped to the catalog version and OpenAPI
snapshot. The frontend requests the full contract only when a REST edge is opened.

Remote requests allow only HTTP(S) hosts from the configured allowlist. DNS results
and every redirect target are checked against loopback, link-local, multicast and
cloud metadata addresses; response time and size are bounded.

## Consequences

- Catalog upload and graph navigation remain available during collection failures.
- Updating source rules cannot mutate historical results; a new run creates a new
  snapshot.
- Identical documents consume one physical gzip object even across services and
  collections.
- The application stores no OpenAPI source credentials. Authentication support, if
  introduced later, must use write-only secrets rather than profile responses.
- Collection depends on backend network reachability to the configured DEV hosts.
