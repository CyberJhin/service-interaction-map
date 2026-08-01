# ADR 0011: Saved-map visibility and role-based access

Status: Accepted

## Context

Catalog roles control access to the shared service schema, but a prepared map is a
separate working artifact. Users need to publish useful views without allowing every
catalog participant to overwrite them, and they need to invite selected collaborators
to a map that remains otherwise private.

## Decision

Each saved map has `PRIVATE` or `SHARED` visibility and a separate membership table
with `VIEWER`, `EDITOR` and `OWNER` roles.

- `PRIVATE`: only explicit map members can discover and open the map.
- `SHARED`: every user who can access the catalog receives an implicit VIEWER role.
- An explicit membership overrides the implicit shared role.
- VIEWER reads and copies; EDITOR also updates state and metadata; OWNER also manages
  visibility and memberships and may delete the map.
- At least one explicit OWNER must remain.
- A target user must already have access to the containing catalog.
- Copies and revision-migration copies are always new private maps owned by the actor.

The original `owner_id` remains provenance for the first owner. Effective permissions
come from `saved_map_membership`, allowing multiple owners. Private maps deliberately
remain hidden even from global administrators unless they are explicitly invited;
administrators see shared maps through their global catalog access.

Flyway V4 marks existing maps private and grants their existing owner the OWNER role.
First-run legacy claiming performs the same ACL backfill transactionally when the first
administrator is created after migration.

## Consequences

- Sharing a map does not grant access to its catalog.
- Removing catalog access makes every map in that catalog inaccessible immediately.
- Publishing or closing a map increments its optimistic-lock version, preventing silent
  overwrites while another editor is working.
- Future team/group grants can be added alongside user memberships without changing the
  saved map state format.
