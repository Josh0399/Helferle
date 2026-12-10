# 0003 Sync-ready schema

Status: accepted
Date: 2026-12-10

## Context
Sync is planned for later, first file-based. Retrofitting identifiers and
change tracking into an existing database is painful.

## Decision
Every table uses UUID primary keys and has created_at, updated_at and
deleted_at (soft delete, also used as sync tombstone). Timestamps are UTC
epoch milliseconds. Schema migrations are used from the start.

## Consequences
- Slightly more work per table now.
- Deleting is reversible (trash), which also protects against AI mistakes.
- Merge logic can later be simple last-write-wins per row.
