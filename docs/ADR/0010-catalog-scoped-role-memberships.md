# ADR 0010: Catalog-scoped role memberships

Status: Accepted

## Context

Local accounts originally shared every catalog. Multiple teams need independent
catalog workspaces without duplicating accounts or exposing unrelated service maps.
Saved maps already belong to individual users and remain private inside an accessible
catalog.

## Decision

Store a membership for each `(catalog_id, user_id)` with one of three roles:

- `VIEWER` reads services, graphs, revisions and owns private saved maps;
- `EDITOR` adds catalog revisions and changes catalog-level corrections;
- `OWNER` additionally manages memberships and deletes the catalog.

Every authenticated account may import a new catalog and becomes its owner. A global
`ADMIN` can access and manage all catalogs for installation recovery and support.
At least one explicit owner must remain. Existing catalogs are assigned to the earliest
administrator by Flyway V3, while a first administrator created after a fresh V3 install
claims any legacy catalogs transactionally.

Authorization is enforced in the backend service/controller boundary. The frontend
hides unavailable mutation controls for clarity, but it is not a security boundary.

## Consequences

- Users can work with several shared catalogs without seeing catalogs they were not granted.
- Catalog ownership and private saved-map ownership are independent.
- Account creation remains a global administrator action; catalog owners grant only access
  to an already existing local username.
- Future organization/SSO groups can be introduced behind the membership repository without
  changing catalog data or saved-map state.
