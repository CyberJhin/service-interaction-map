# ADR 0008: PostgreSQL and persistent source storage

## Status

Accepted for the saved-maps feature branch.

## Decision

Catalog metadata, immutable revision snapshots, normalized services and relations, and saved maps are stored in PostgreSQL. Flyway owns the database schema.

Uploaded ZIP archives remain outside PostgreSQL in a persistent Docker volume. Database revisions reference the archive using `source_storage_key`; SHA-256 protects identity and detects duplicate uploads.

On first PostgreSQL startup, catalogs in the former `data/catalogs` layout are copied transactionally into the database and source volume. The original files are mounted read-only and are not deleted. Repeated startup is idempotent because an existing catalog is never imported twice.

## Rationale

- PostgreSQL provides transactions, constraints, indexes and safe concurrent updates.
- Large immutable archives do not inflate tables, WAL or database backups.
- Keeping immutable revision JSON snapshots preserves exact compatibility while normalized service and relation tables support future database queries.
- Database dumps and source archives are backed up as one logical package.

## Operations

- Create backup: `powershell -File scripts/backup.ps1`
- Restore backup: `powershell -File scripts/restore.ps1 -BackupDirectory <path>`
- `docker compose down` preserves both named volumes.
- `docker compose down -v` deletes database and source volumes and must not be used unless permanent removal is intended.
