# Implementation status

Last updated: 2026-08-04

## Roadmap

| Stage | Scope | Status |
|---|---|---|
| 1 | Backend parsing core | Complete |
| 2 | Resolution and graph | Complete |
| 3 | REST API and persistence | Complete |
| 4 | Frontend foundation | Complete |
| 5 | Layout and details | Complete |
| 6 | Diagnostics and overrides | Complete |
| 7 | Export and hardening | Complete |
| 8 | Saved maps and immutable catalog revisions | Complete |
| 9 | PostgreSQL persistence and source storage | Complete |
| 10 | Local users and authorization | Complete |
| 11 | Multiple catalogs and catalog-scoped access | Complete |
| 12 | Private and shared saved maps | Complete |
| 13 | Collaboration and saved-map history | Complete |
| 14 | Centralized OpenAPI contracts for REST relations | Complete in feature branch |
| 15 | Production-grade Integration Change Review | Complete in feature branch |

## Stage 1 acceptance checklist

- [x] Kotlin/Spring Boot mono-repo backend skeleton.
- [x] YAML is parsed as an untyped Jackson tree.
- [x] Environment and Spring placeholders are preserved without resolution.
- [x] A malformed YAML file is reported without aborting the whole catalog.
- [x] Service identity uses `spring.application.name`, directory, then filename.
- [x] Service identifiers are normalized without removing meaningful suffixes.
- [x] REST `integration.*` extraction supports `base-url` and `baseUrl`.
- [x] Endpoint templates are retained as details with provenance.
- [x] Stream binding extraction supports direction suffixes, aliases, and group inference.
- [x] Binder registry and default binder inference are supported.
- [x] Fixture contains producer and consumer bindings for one destination.
- [x] Debug JSON output is available through an application property.
- [x] Core unit tests pass.
- [x] Multiple config files in one service directory are diagnosed.
- [ ] YAML source line and column provenance (non-blocking for MVP).
- [x] Stage 1 fixture matrix covers invalid YAML, duplicate IDs, multiple configs,
  unsupported YAML shape, producer/consumer matching, ambiguity, broker conflict,
  and cycles.

## Stage 2 acceptance checklist

- [x] REST resolution follows exact ID, alias, normalization, similarity, unresolved.
- [x] Similar candidates remain ambiguous rather than being selected silently.
- [x] Unresolved REST dependencies remain graph nodes with diagnostics.
- [x] Destination matching uses exact trimmed values.
- [x] One producer creates one technical candidate per consumer.
- [x] Missing producer/consumer and unknown direction are diagnosed.
- [x] Conflicting known brokers prevent automatic relation creation.
- [x] A known broker can supplement an unknown side with reduced confidence.
- [x] Self-relations are preserved, diagnosed, and hidden by default in queries.
- [x] Technical interactions aggregate by directed service pair.
- [x] Relation IDs are stable for identical service pairs.
- [x] BFS supports OUTGOING, INCOMING, BOTH, cycles, and minimum levels.
- [x] Depth, protocol, unresolved, self-loop, and search filters are supported.
- [x] Graphs over 300 visible nodes receive `GRAPH_TOO_LARGE`.
- [x] Stage 2 unit and fixture integration tests pass.

## Stage 3 acceptance checklist

- [x] Multipart ZIP import is available at `POST /api/v1/catalogs`.
- [x] Synchronous import returns `201 Created` with a `READY` catalog.
- [x] ZIP traversal, absolute paths, depth, file count, expanded size, and
  compression ratio are limited.
- [x] Uploaded filenames are ignored and ZIP entries are materialized only as
  regular files.
- [x] A single wrapper directory in an uploaded ZIP is detected automatically.
- [x] Catalog status and import summary are persisted.
- [x] Services support listing, search, and detail queries.
- [x] Graph API supports root, depth, direction, protocol, unresolved, and
  self-loop parameters.
- [x] Relation details and filtered diagnostics endpoints are available.
- [x] Alias updates persist and rebuild the graph without another upload.
- [x] Current graph view exports as normalized JSON.
- [x] Catalog deletion removes its local storage.
- [x] State is atomically written to `data/catalogs/<catalogId>/`.
- [x] `source.zip`, normalized catalog, diagnostics, aliases, and overrides
  files are created.
- [x] RFC 7807 error responses include a stable application error code.
- [x] OpenAPI is exposed at `/api-docs` and Swagger UI at `/swagger-ui.html`.
- [x] Actuator health, info, and metrics endpoints are enabled.
- [x] Requests receive `X-Request-ID`; imports add catalog ID to MDC.
- [x] Upload-to-graph integration tests pass.

## Stage 4 acceptance checklist

- [x] React 19, strict TypeScript, and Vite frontend created.
- [x] React Router implements upload, map, services, diagnostics, and settings routes.
- [x] TanStack Query owns catalog, services, graph, and diagnostics server state.
- [x] Zustand owns node/edge selection, sidebar, layout, and minimap UI state.
- [x] ZIP drag-and-drop upload handles loading and RFC 7807 errors.
- [x] Successful import selects an initial root and opens the map.
- [x] API client covers import, status, services, graph, relation, and diagnostics.
- [x] Map filters serialize root, depth, direction, protocols, search, and layout in URL.
- [x] React Flow renders accessible HTML service cards and directed protocol edges.
- [x] Root service, unresolved service, selected state, and warnings are visually distinct.
- [x] Toolbar supports root, depth, direction, protocols, layout, search, fit, and reset.
- [x] Double-clicking a service changes the root without uploading again.
- [x] Basic details panel opens for selected services and relations.
- [x] Services and diagnostics screens use live API data.
- [x] Desktop, compact desktop, tablet, and mobile shell styles are included.
- [x] Design tokens cover spacing, radii, shadows, neutrals, and protocol colors.
- [x] Keyboard focus and accessible labels are present on primary controls.
- [x] Component and deterministic layout tests pass.
- [x] Strict TypeScript production build succeeds.

## Stage 5 acceptance checklist

- [x] Layout calculation runs in a dedicated Web Worker.
- [x] Layered layout uses ELK with splines, node/layer spacing, crossing
  minimization, and a deterministic random seed.
- [x] Layered direction reacts to OUTGOING and INCOMING graph direction.
- [x] Radial layout groups nodes by BFS level.
- [x] Radial peers are sorted by barycenter against the previous level.
- [x] Multiple deterministic iterations reduce unstable ordering.
- [x] Card dimensions and crowded-level circumference are included in radial spacing.
- [x] Crowded radial levels display a layered-layout recommendation.
- [x] Identical graph queries produce stable positions.
- [x] Layout progress and ELK fallback states are visible without blocking the UI.
- [x] Service details show IDs, source YAML, relation counts, protocols, and diagnostics.
- [x] Service actions support making the node root and showing only its neighbors.
- [x] Relation details group REST, endpoints, messaging, provenance, and diagnostics.
- [x] Messaging relation details retain producer/consumer group and binder metadata.
- [x] Hovering nodes highlights neighbors and dims unrelated nodes/edges.
- [x] Hovering an edge highlights its source and target.
- [x] Escape and pane click close the details panel.
- [x] Layout and details component tests pass.
- [x] Frontend production build and backend regression tests pass.

## Stage 6 acceptance checklist

- [x] Binding overrides are immutable domain values stored separately from raw YAML.
- [x] Direction and broker overrides are applied above automatic inference.
- [x] Resolved unknown-direction/broker diagnostics are removed after rebuild.
- [x] Aliases and binding overrides persist in normalized catalog state and YAML files.
- [x] Settings API returns aliases, source-of-use, bindings, inference, and overrides.
- [x] Alias update and delete operations rebuild the graph.
- [x] Binding override update and delete operations rebuild the graph.
- [x] Unknown services, aliases, and bindings return RFC 7807 errors.
- [x] Settings screen provides working alias creation, editing, and deletion.
- [x] Settings screen lists binding destination, inferred values, and manual values.
- [x] Every settings mutation asks for confirmation before rebuild.
- [x] Diagnostics filters cover severity, code, service, and unresolved-only.
- [x] Diagnostics table shows severity, code, service, target/destination, source, and action.
- [x] Unresolved and ambiguous REST diagnostics can create aliases in context.
- [x] Unknown binding direction/broker diagnostics can create overrides in context.
- [x] Query caches for graph, status, diagnostics, settings, and details invalidate after rebuild.
- [x] Upload-to-override integration test proves a relation appears without re-upload.
- [x] Settings and diagnostic action component tests pass.

## Stage 7 acceptance checklist

- [x] The current map viewport exports to PNG at 1× or 2× scale.
- [x] PNG export supports a white or transparent background.
- [x] Browser controls, minimap, detail panel, and transient states are excluded
  from image exports.
- [x] PNG and SVG exports can include an optional title and protocol legend.
- [x] SVG export retains browser-rendered text in a vector container.
- [x] Normalized JSON export is served by the backend for the active graph query.
- [x] Route-level lazy loading separates map, editors, lists, and upload bundles.
- [x] ELK calculation remains isolated in a Web Worker with visible progress.
- [x] A 500-service, 2,000-relation graph query is covered by a 300 ms timeout test.
- [x] A 200-node radial layout is covered by the three second MVP budget.
- [x] ZIP security tests cover traversal, absolute paths, depth, file count,
  expanded size, and compression ratio.
- [x] CORS uses an explicit, configurable origin allow-list.
- [x] Production nginx adds CSP, frame, content-type, referrer, and permissions headers.
- [x] Production backend logs are structured JSON with request and catalog MDC.
- [x] Local, test, and production Spring profiles are provided.
- [x] Backend and frontend multi-stage Docker images build successfully.
- [x] The backend image runs as an unprivileged user and exposes a readiness probe.
- [x] Docker Compose provides health-gated startup and persistent catalog storage.
- [x] Playwright covers ZIP upload, graph filters, relation details, and export UI.
- [x] Visual regression covers 1280×800, 1440×900, and 1920×1080.
- [x] Export and production-boundary decisions are recorded in ADR 0007.

## Verification

`gradlew.bat :backend:cleanTest :backend:test` passed on 2026-07-27 with
Java 21: 36 tests, 11 suites, 0 failures.

`npm.cmd test` passed on 2026-07-27: 5 tests, 2 files, 0 failures.

`npm.cmd run build` passed on 2026-07-27 with a production Vite bundle.

Stage 5 verification on 2026-07-27:

- backend: 36 tests, 0 failures, `bootJar` built;
- frontend: 6 tests in 3 files, 0 failures;
- strict TypeScript and Vite worker production build passed.

Stage 6 verification on 2026-07-28:

- backend: 37 tests, 0 failures;
- frontend: 8 tests in 4 files, 0 failures;
- strict TypeScript and Vite production build passed.

Stage 7 verification on 2026-07-28:

- backend: 41 tests in 12 suites, 0 failures; production `app.jar` built;
- frontend: 11 tests in 5 files, 0 failures;
- ESLint: 0 errors and 0 warnings across application, tests, and e2e sources;
- Playwright: 4 scenarios, 0 failures, including radial and layered worker checks
  plus 3 visual baselines;
- strict TypeScript and Vite production build passed;
- `docker compose config` passed;
- backend and frontend production images built successfully from clean Linux images;
- running Compose stack reported backend `Healthy`, nginx returned `200`, and
  `/actuator/health` through the frontend proxy returned `UP`;
- CSP and the remaining nginx security headers were verified on the live response.

## Stage 9 acceptance checklist

- [x] Flyway owns the PostgreSQL schema.
- [x] Catalogs, immutable revision snapshots and saved maps use transactional repositories.
- [x] Services and relations are persisted in normalized, indexed revision tables.
- [x] Optimistic saved-map updates use an atomic version predicate.
- [x] Original ZIP/YAML sources use a separate persistent Docker volume.
- [x] Existing JSON catalogs and saved maps are imported once without deleting their files.
- [x] PostgreSQL and source volumes have coordinated backup and restore scripts.
- [x] Docker Compose waits for PostgreSQL readiness before starting the backend.
- [x] Full backend/frontend/E2E and live Docker restart verification.

## MVP acceptance summary

Catalog revision verification on 2026-08-01:

- immutable file snapshots with SHA-256 and legacy-catalog migration;
- revision-aware graph, service source and saved-map APIs;
- comparison and saved-map migration-copy integration tests;
- frontend unit tests: 53 passed;
- Playwright: 18 scenarios passed, including the complete revision workflow;
- production TypeScript/Vite build and ESLint passed.

PostgreSQL persistence verification on 2026-08-01:

- backend: 64 tests passed, including PostgreSQL 16 Testcontainers, transaction rollback,
  optimistic locking and idempotent legacy migration;
- frontend: 53 unit tests passed; ESLint and production Vite build passed;
- Playwright: all 18 scenarios passed against the updated stack;
- 14 existing catalogs, 15 revisions, 359 normalized services, 424 normalized
  relations and 1 saved map migrated into PostgreSQL;
- original YAML was read from the separate source volume through its database storage key;
- PostgreSQL restart preserved all data and the backend connection recovered;
- backup produced a PostgreSQL custom dump, source archive and matching SHA-256 manifest;
- the dump restored successfully into an isolated verification database containing all 14 catalogs;
- nginx continued proxying successfully after backend recreation through dynamic Docker DNS.

## Stage 10: local users and authorization

- [x] One-time installation setup creates the first administrator without default credentials.
- [x] Public account creation closes after setup; administrators create later accounts.
- [x] Passwords use BCrypt cost 12 and never leave the identity layer as hashes.
- [x] Server-side sessions use an HttpOnly, SameSite cookie and rotate on login.
- [x] State-changing API calls require a cookie/header CSRF token pair.
- [x] Catalogs and immutable revisions remain shared reference data.
- [x] Saved maps are owner-scoped and expose creator/last-editor metadata.
- [x] Legacy unowned maps transfer atomically to the first administrator.
- [x] PostgreSQL indexes support username lookup and owner-scoped map listing.
- [x] The frontend includes first-run setup, login, logout and administrator user management.

Local-account verification on 2026-08-01:

- backend: 65 tests passed, including PostgreSQL 16 setup, CSRF, role checks and
  owner-isolated saved-map workspaces;
- frontend: 55 unit tests passed; ESLint and production TypeScript/Vite build passed;
- Playwright: all 18 catalog, graph, revision and saved-map scenarios passed with four workers;
- live Docker PostgreSQL upgraded from Flyway V1 to V2 while preserving 14 catalogs
  and one legacy saved map; the first-admin screen opened without console errors;
- unauthenticated catalog access returned 401, setup without CSRF returned 403,
  and the application deliberately remains in first-run state with no default credentials.

## Stage 11: multiple catalogs and catalog-scoped access

- [x] The authenticated home page lists every catalog visible to the current user.
- [x] Any authenticated user can create a catalog and becomes its OWNER.
- [x] OWNER grants VIEWER, EDITOR or OWNER access by an existing local username.
- [x] VIEWER can read the catalog and maintain private saved maps.
- [x] EDITOR can also upload revisions and change catalog configuration.
- [x] OWNER can also manage access and delete the catalog; the last owner cannot be removed.
- [x] Global administrators can manage all catalogs without a separate membership row.
- [x] Flyway V3 backfills legacy catalogs to the earliest administrator.
- [x] Navigation returns from global user administration to the originating catalog.

Catalog-access verification on 2026-08-01:

- backend: 65 tests passed from a clean rerun, including PostgreSQL 16 migration,
  catalog isolation, VIEWER denial, EDITOR revision upload and last-owner protection;
- frontend: 57 unit tests passed; ESLint passed; production Vite output was generated;
- Playwright: all 19 catalog, graph, revision and saved-map scenarios passed, including
  the multi-catalog workspace home and visual baselines at three viewport sizes;
- live Docker PostgreSQL upgraded from Flyway V2 to V3 with all 15 catalogs preserved,
  15 owner memberships created and zero catalogs left without an owner.

## Stage 12: private and shared saved maps

- [x] Every saved map has `PRIVATE` or `SHARED` visibility.
- [x] Private maps are discoverable only by explicit map members.
- [x] Shared maps give all catalog participants an implicit VIEWER role.
- [x] Explicit OWNER, EDITOR and VIEWER memberships control map mutations.
- [x] Only OWNER changes visibility, manages access and deletes a map.
- [x] EDITOR updates map state and metadata; VIEWER can open and create a private copy.
- [x] The last map owner cannot be removed or demoted.
- [x] Users without catalog access cannot receive map access.
- [x] Existing maps migrate to private ownership through Flyway V4.
- [x] The UI provides map scope filters, visibility/role badges and an access dialog.

Saved-map sharing verification on 2026-08-01:

- backend: 65 tests passed from a clean rerun; PostgreSQL integration covers private discovery, explicit VIEWER denial, implicit
  SHARED viewing, EDITOR updates, last-owner protection and return to PRIVATE;
- frontend: 58 unit tests passed; ESLint and the production TypeScript/Vite build passed;
- Playwright: all 20 scenarios passed, including publishing a map and closing it back
  to private without regressing navigation, conflict handling or graph visuals;
- live Docker stand: backend, frontend and PostgreSQL are healthy, Flyway V4 is applied,
  both existing maps have an explicit OWNER and no map is left without an owner.

## Stage 13: collaboration and saved-map history

- [x] Every successful content or visibility mutation creates an immutable version snapshot.
- [x] Restoring an older snapshot creates a new version and preserves current visibility and memberships.
- [x] VIEWER can inspect history and audit; EDITOR and OWNER can restore versions.
- [x] Optimistic-lock conflicts expose expected and actual versions without discarding local UI state.
- [x] Content, restore, visibility and member-management actions are written to an append-only audit stream.
- [x] Changes and restores of shared maps create persistent notifications for other catalog participants.
- [x] Users can inspect unread notifications, mark one or all read and open the changed map.
- [x] Flyway V5 backfills the current state of existing maps as the starting history point.
- [x] UI provides version/audit tabs, guarded restoration and a polling notification center.

Collaboration verification on 2026-08-01:

- backend: all 65 tests passed from a clean rerun; PostgreSQL integration covers immutable
  versions, restore, stale restore conflicts, audit, notification delivery and read state;
- frontend: all 58 unit tests passed; ESLint and production TypeScript/Vite build passed;
- Playwright: all 21 scenarios passed, including history/audit rendering, restore requests,
  stale-edit recovery and the existing graph visual baselines;
- live Docker stand: backend, frontend and PostgreSQL are healthy, Flyway V5 is applied,
  and both existing maps have a current immutable history snapshot with no gaps.

## Stage 14: centralized OpenAPI contracts

- [x] A global, ADMIN-only DEV profile configures common, individual and dynamically added custom URL templates.
- [x] Case-insensitive `ch-` routing, fallback, retries and remembered successful sources.
- [x] Backend preview/probe validates templates without exposing browser network access.
- [x] Catalog version creation starts bounded asynchronous collection in production.
- [x] Collection journal provides progress, attempts, retry-errors, cancel and immutable details.
- [x] Raw JSON/YAML is gzip-compressed and deduplicated by SHA-256 in persistent storage.
- [x] PostgreSQL stores documents, operations, schemas, diagnostics, matches and audit events.
- [x] OpenAPI 3.x and Swagger 2.0 schemas support refs, arrays, nested objects, enums and composition.
- [x] REST paths are normalized and matched only against the target service document.
- [x] Multiple methods stay explicitly ambiguous and an editor can store a snapshot-scoped override.
- [x] DTO, status code, content type and parameter details load lazily in the REST side panel.
- [x] Nested integration endpoint groups and chained local `base-url` placeholders are extracted and normalized.
- [x] Complex DTO are rendered in a wider collapsible schema explorer with required/type/enum/composition markers.
- [x] HTTP(S) allowlists, redirect revalidation, DNS/IP checks, timeouts and response limits protect fetches.

OpenAPI contract verification on 2026-08-04 (latest follow-up):

- backend: 89 tests passed, including PostgreSQL 16 persistence and a
  bounded 100-service collection with one deduplicated physical document;
- frontend: 67 tests in 21 files passed; ESLint and production TypeScript/Vite build passed;
- manual isolated-Docker regression verified non-blocking catalog import, `REST · N`
  edge labels, collection journal error states and the unavailable-contract side panel;
- production Compose images rebuilt successfully and the application health checks passed.

## Stage 15: production-grade Integration Change Review

- [x] Every discovered `config.*` receives a file-level parser status, reason,
  diagnostics and extracted REST/binding counts.
- [x] Raw stored OpenAPI snapshots are classified with openapi-diff as
  `BREAKING`, `COMPATIBLE` or `UNKNOWN` with exact evidence.
- [x] Removed relations focus the source revision; added/modified relations focus the target.
- [x] Manual coverage has an immutable previous/current history with actor and timestamp.
- [x] Markdown, escaped HTML and optional JSON reports are rendered by the backend.
- [x] Fixture v1/v2 integration regression covers REST, messaging, malformed YAML,
  redaction-at-rest, coverage history, OpenAPI compatibility and safe exports.
- [x] The dependency decision is recorded in ADR 0014.

Verification on 2026-08-15:

- backend: 108 tests passed, including the OpenAPI compatibility matrix, parser
  coverage, report escaping and the complete fixture v1→v2 API flow;
- frontend: 70 tests in 22 files passed; ESLint reported no errors;
- strict TypeScript and the Vite production build passed;
- Compose configuration validation passed (the local Docker CLI emitted only a
  warning that its user-level config file was inaccessible in the test sandbox).

Security and compatibility hardening verification on 2026-08-15:

- backend: 120 tests passed with no failures or skips; regressions include
  Swagger 2.0 canonicalization, path-item effective parameters, report-value
  redaction and partial `UNKNOWN` responses/exports for corrupt storage;
- frontend: clean `npm ci` completed, 70 tests in 22 files passed, ESLint
  reported no errors, and the production TypeScript/Vite build passed;
- `git diff --check` and `docker compose config` passed; Docker Compose emitted
  only the known sandbox warning while reading the user-level Docker config.

Parameter-reference and complex-spec hardening verification on 2026-08-15:

- backend: 131 tests passed with no failures or skips; exact regressions cover
  OpenAPI 3 and Swagger 2 path/operation parameter refs, target pointers,
  overrides, missing/remote/cyclic refs, global contract changes and the
  fixture-based complex/large specification matrix;
- frontend: clean `npm ci` completed, 70 tests in 22 files passed, ESLint
  reported no errors, and the production TypeScript/Vite build passed;
- `git diff --check` and `docker compose config` passed;
- npm emitted a non-blocking warning that this workstation's registry is
  configured over plaintext HTTP; this is an external environment setting.

The implementation covers the staged MVP scope from parsing and explicit
diagnostics through resolution, aggregated relations, BFS graph queries,
persistence, interactive visualization, correction workflows, export, and
self-hosted production packaging. YAML source line/column provenance remains
the only explicitly non-blocking Stage 1 item.

`npm ci` reported seven high-severity advisories in the complete frontend
build dependency tree. A detailed remote `npm audit` was not submitted
automatically because it uploads the dependency inventory. The final nginx
image contains only compiled static assets, not `node_modules`; advisory
triage still remains a recommended supply-chain follow-up.
