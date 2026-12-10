# 0002 Local-first: one SQLite file as source of truth

Status: accepted
Date: 2026-12-10

## Context
Privacy and offline use are core goals. No registration, no required server.

## Decision
All data lives in one SQLite database on the device. The core works without
a network. Sync is optional and comes later.

## Consequences
- Easy backup and export of one file.
- The existing workout database (SQLite) can be imported directly.
- Sharing or multi-device use needs a sync layer later.
