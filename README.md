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

Catalog data is stored under `./data/catalogs` by default. Override it with
`SERVICE_MAP_DATA_DIR`.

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

Catalog state is bind-mounted from `./data` into `/app/data`. For deployment on
a different origin, set `SERVICE_MAP_CORS_ALLOWED_ORIGINS` in
`docker-compose.yml` or the container environment. Multiple origins are
comma-separated.

Stop the stack without deleting catalog data:

```powershell
docker compose down
```
