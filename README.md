# Service Interaction Map

Self-hosted application that parses microservice YAML configuration and builds a
normalized interaction graph. The implementation follows
[`service-interaction-map-spec/SPEC.md`](service-interaction-map-spec/SPEC.md).

## Current scope

Stages 1 through 7 are complete. The backend currently includes safe YAML tree
parsing, service identity discovery, REST and Spring Cloud Stream extraction,
explicit diagnostics, target resolution, destination matching, relation
aggregation, normalized graph construction, filtered BFS graph queries, ZIP
upload, local persistence, and a documented REST API. The React frontend
provides catalog upload, URL-driven filters, a React Flow map, service list,
diagnostics, deterministic radial/ELK layouts, grouped technical details,
contextual diagnostic actions, persistent alias/binding override editors, and
PNG, SVG, and normalized JSON export. Production packaging includes a non-root
backend image, an nginx frontend with API proxy and security headers,
configurable CORS, JSON logging, health checks, and persistent catalog storage.
PostgreSQL-backed local accounts provide session authentication,
administrator-managed users, private saved-map workspaces, and catalog-scoped
VIEWER, EDITOR and OWNER permissions. Saved maps can remain private or be shared
with every catalog participant, with optional per-user map roles.

The OpenAPI contract collector enriches REST relations without changing the
catalog ZIP format. Administrators configure a global DEV source profile under
**Администрирование → Источники OpenAPI**, preview and probe generated URLs, and
inspect immutable collection snapshots in **Журнал сборов**. Production starts a
background collection after each catalog version is created. REST edges remain
available while collection is running; opening an edge loads the saved request
and response DTO contract separately. Ambiguous HTTP methods are shown as
explicit candidates and may be resolved by a catalog editor.

## Run tests

```shell
./gradlew :backend:test
```

On Windows:

```powershell
.\gradlew.bat :backend:test
```

## Inspect a local catalog as JSON

```powershell
.\gradlew.bat :backend:bootRun --args="--service-map.debug-catalog-path=../fixtures/basic-catalog"
```

The path is resolved relative to the `backend` project working directory.

## Run the backend API

```powershell
.\gradlew.bat :backend:bootRun
```

Useful local endpoints:

- API documentation: `http://localhost:8080/swagger-ui.html`
- OpenAPI JSON: `http://localhost:8080/api-docs`
- Health: `http://localhost:8080/actuator/health`

Without the production profile, catalog data is stored under
`./data/catalogs` for lightweight local development and tests. Docker uses
PostgreSQL for catalogs, revisions, normalized services/relations and saved
maps. Original ZIP/YAML sources and gzip-compressed, SHA-256-deduplicated
OpenAPI documents are kept in a separate persistent volume.

## Run the frontend

With the backend running on port 8080:

```powershell
cd frontend
npm.cmd install
npm.cmd run dev
```

Open `http://localhost:5173`. Vite proxies `/api` and `/actuator` requests to
the backend.

Frontend verification:

```powershell
npm.cmd test
npm.cmd run build
npm.cmd run e2e
```

The Playwright suite starts the backend and frontend automatically, runs in
Microsoft Edge, and compares radial layouts at 1280×800, 1440×900, and
1920×1080 with committed visual baselines.

## Demo catalog with diverse relations

Upload `fixtures/rich-cross-cluster-demo.zip`, select
`commerce-hub-service` as the key service, and set depth 2. The fixture contains
two dense service groups, REST/Kafka/RabbitMQ/generic messaging relations,
reciprocal and cross-cluster links, multi-protocol pairs, and unresolved external
messaging participants. Its source is reproducible with:

```powershell
node fixtures/generate-rich-cross-cluster-demo.mjs
```

## Run with Docker

With Docker Desktop or another Linux Docker Engine running:

```powershell
docker compose up --build
```

Open `http://localhost:8088`. The frontend container proxies `/api` and
`/actuator` to the backend. Swagger UI remains available directly at
`http://localhost:8080/swagger-ui.html`.

On the first opening, the application redirects to `/setup`. Create the first
administrator there; no default login or password exists. After setup, public
registration is closed. Administrators create additional local accounts from
the **Пользователи** page. Any authenticated user can create a catalog and
becomes its owner. Owners grant access by login on the catalog's **Доступ**
page: VIEWER can inspect the catalog and keep private saved maps, EDITOR can
also upload revisions and edit catalog configuration, and OWNER can additionally
manage members and delete the catalog. Global administrators can access and
manage every catalog. Existing catalogs and unowned maps are assigned to the
first administrator during upgrade.

Saved maps have independent access rules. `PRIVATE` maps are visible only to
their owners and explicitly invited users. `SHARED` maps are visible to every
participant of the catalog as VIEWER; an explicit map membership may promote a
user to EDITOR or OWNER. EDITOR can update map state and metadata, OWNER can also
change visibility, grant access and delete the map. Copying any accessible map
always creates a new private map owned by the current user.

Every successful save creates an immutable map version. The **История и аудит**
dialog shows who changed the map and lets an EDITOR or OWNER restore an older
snapshot through a new version without rolling back current access rules. A stale
save returns the expected and actual versions, while the UI keeps local changes and
offers reload or a private copy. Changes to shared maps create persistent in-app
notifications for the other catalog participants; read state survives restarts.

Authentication uses a server-side session and CSRF protection. For an HTTPS
deployment set `SESSION_COOKIE_SECURE=true` in the Compose environment. The
default `false` value is intended only for local HTTP access.

The first PostgreSQL startup imports former catalogs from `./data` without
changing or deleting those files. Subsequent starts skip catalogs already in
the database. PostgreSQL and uploaded source archives use separate named Docker
volumes. For deployment on a different origin, set
`SERVICE_MAP_CORS_ALLOWED_ORIGINS` in `docker-compose.yml` or the container
environment. Multiple origins are comma-separated.

Stop the stack without deleting catalog data:

```powershell
docker compose down
```

Do not add `-v` unless the database and source archives must be permanently
deleted. Create a coordinated database/files backup with:

```powershell
powershell -File scripts/backup.ps1
```

Restore it during a maintenance window with:

```powershell
powershell -File scripts/restore.ps1 -BackupDirectory ./backups/service-map-YYYYMMDD-HHMMSS
```
