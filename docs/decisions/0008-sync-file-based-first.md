# 0008 Sync: file-based first

Status: accepted
Date: 2026-12-11

## Context
Multi-device use needs sync later. A sync server costs money, needs
accounts and moves data off the device, which conflicts with ADR 0002
and the near-zero cost goal.

## Decision
The first sync will be file-based: the app exports and imports changes
through a file the user controls (for example in their own cloud drive).
Merging uses the sync-ready schema from ADR 0003: UUIDs, `updated_at` for
last-write-wins per row, and `deleted_at` as tombstone.
A server-based sync is out of scope until file-based sync proves too
limited.

## Consequences
- No server, no accounts, no running costs.
- The user decides where the data goes.
- Sync is not real-time; conflicts resolve per row, not per field.
- "Delete forever" in the trash removes the row and with it the tombstone.
  Before sync is built, it must keep a minimal tombstone (id and
  `deleted_at`) instead, or a deleted todo could come back from another
  device.
