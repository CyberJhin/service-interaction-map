# ADR 0012: saved-map history, audit and notifications

## Status

Accepted for the saved-maps feature branch.

## Decision

Every successful map mutation writes an immutable snapshot keyed by map id and
monotonically increasing optimistic-lock version. Restoring an older snapshot
never rewrites history: it creates a new head version. Restore copies map content,
name, description and catalog revision, but keeps current visibility and memberships.

Security-relevant and collaborative actions are also appended to a separate audit
stream. It records the actor, timestamp, action, resulting version and compact
details for content changes, restore, visibility changes and member management.

When a shared map is changed or restored, every other enabled participant of its
catalog receives a persistent notification. The actor is excluded. Notifications
have per-user read state and are polled by the web client; no websocket broker is
required for this stage.

## Consequences

- History is durable and cannot be silently edited through the application API.
- Optimistic-lock conflicts expose expected and actual versions and preserve the
  user's local graph until they reload or save a private copy.
- Restore is safe for EDITOR because it cannot roll back sharing or access rules.
- Notifications survive restarts but may arrive with polling latency of up to 15 seconds.
- Deleting a map removes its version snapshots; audit records remain until the catalog
  is deleted. This is application audit, not a regulatory immutable archive.
