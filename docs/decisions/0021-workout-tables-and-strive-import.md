# 0021 Own workout tables and import of a Strive backup

Status: accepted
Date: 2026-12-14

## Context
The workout data lives in another app (Strive), which can export its SQLite database. It should be
searchable and later editable in Helferle, and newer backups should be importable again.

## Decision
- **Own tables** (`workout_*`), not a copy of Strive's schema. Rows have Helferle UUIDs; the Strive
  id is kept in `source_id` (unique, NULL for rows made in Helferle) and only used for matching.
- **The file wins** on a new import: known rows are overwritten when they differ. The trash state is
  never touched, and rows made in Helferle are never touched. The user is warned before.
- **No note gets lost:** a note whose owner is missing, or belongs to a routine, becomes a journal note.
- **On the device only.** The file is copied to the cache, read with plain SQL through a small
  `SourceDatabase` interface (not an SQLDelight database, so no schema version or upgrade applies)
  and deleted. The whole import is one transaction.

## Consequences
- Something removed in Strive stays in Helferle. A newer backup cannot say what was deleted, and
  guessing from missing rows could trash data after importing an old or partial file.
- Personal records are not imported; they can be computed from the sets.
- Routines, plans, supersets, tags and body weight are not imported.
- Distances are stored as entered, because the file does not say reliably which unit they are in.
