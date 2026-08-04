# ADR 0009: Local accounts and private saved-map workspaces

## Status

Accepted for the saved-maps feature branch.

## Decision

The application authenticates users with local accounts stored in PostgreSQL.
The first browser that opens an empty installation is directed to one-time setup
and creates the initial administrator. Public registration is then permanently
closed; only an administrator can create additional `ADMIN` or `USER` accounts.

Passwords are hashed with BCrypt (cost 12) and are never returned by the API.
Authentication uses a server-side HTTP session in an `HttpOnly`, `SameSite=Lax`
cookie. Mutating requests require the CSRF token supplied through the companion
`XSRF-TOKEN` cookie and `X-XSRF-TOKEN` header. A successful login rotates the
session identifier.

Catalogs and their revisions remain common reference data. Saved maps form a
private user workspace: every new map has an `owner_id`, and list/read/update/
delete operations are scoped to that owner. Creator and last editor are stored
separately for future sharing. Existing unowned maps are assigned atomically to
the first administrator during initial setup.

## Rationale

- Local accounts allow offline and isolated installations without an external
  identity provider.
- Server-side sessions avoid long-lived credentials in browser storage.
- Private ownership prevents users working with the same catalog from changing
  one another's draft maps.
- Separate owner/creator/editor fields prepare the schema for explicit sharing
  and collaboration without weakening current isolation.

## Operational consequences

- There are no default credentials. Losing all administrator credentials
  requires a controlled database recovery procedure.
- Set `SESSION_COOKIE_SECURE=true` when the application is served over HTTPS.
- User records and ownership metadata are included in the PostgreSQL backup.
- Disabling users and resetting passwords are intentionally deferred to the
  account-lifecycle stage; account creation and workspace isolation are complete.
