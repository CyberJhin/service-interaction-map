# Backend architecture

The backend uses a feature-first Spring Boot package structure. The root
contains business areas, while technical layers live inside the feature that
owns them.

```text
catalog
├── controller / dto / mapper
├── service / repository / model / exception
├── savedmap
│   └── controller / dto / service / repository / model / exception
└── graph
    ├── controller / dto / mapper
    ├── service / model
    └── builder / resolver

parsing
├── service / model
└── archive / extractor / resolver / yaml

openapi
├── controller / dto / service / repository / model
└── client / parser / matching / storage / security

web
├── error
└── filter
```

## Packages

- `catalog` — catalog lifecycle, services, configuration, persistence, and the
  dependency graph owned by a catalog.
- `catalog.savedmap` — named, versioned working views of a catalog graph.
- `parsing` — ZIP/YAML ingestion and normalized configuration extraction.
- `openapi` — global OpenAPI sources, background collection snapshots, DTO
  parsing, and REST-relation contract matching.
- `web` — cross-cutting HTTP error handling and request filters.
- `config` — Spring bean and web configuration.
- `support` — optional development-only helpers.

`PackageStructureTest` keeps source paths aligned with package declarations and
prevents technical concerns such as `controller`, `service`, `dto`, or
`repository` from returning as unrelated root directories.
