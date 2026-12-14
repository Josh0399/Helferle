# Workout import (idea, after the bugfix window)

Not designed yet. Written down on 2026-12-13.

## Wish
- Pick a database file from the existing workout app (ADR 0002) in Helferle.
- It is processed once, so workouts are easy to search, in the app and by the AI.
- **Notes and workouts are the most important things to extract.**
- The AI can do with them whatever the app can.
- A database file can be uploaded again later.

## Open questions
- Uploading again: add only what is new, or also take over changes? What if the
  same entry was edited in Helferle in the meantime?
- Is Helferle read-only for workouts at first, or can workouts be added and edited?
- "Upload again": only into Helferle, or also an export back to the old app?
- Are the notes fine as they are, or should the AI sort or tag them once? That
  would send all notes to Anthropic, so it needs its own consent.

## Starting points
- Reading the file into Helferle's own tables happens on the device and needs no AI.
- New AI access needs a new consent (ADR 0016).
- Workout tools will likely pass the limit of 20 strict tools.
- A real database file is private data and never goes into the repository.

## The file (Strive backup, structure read on 2026-12-13)
- SQLite, `user_version` 89. Text ids in the main tables, so a later upload can be matched by id.
- Workouts: `routine_logs` -> `routine_exercise_logs` -> `routine_exercise_set_logs` (reps, weight,
  distance, kcal, RPE, unit flags per set), with `exercises` (names in several languages).
- Notes in three places: `notes` (title and text), `routine_exercise_notes`, `routine_notes`.
- Also there: routines, plans, measurements, personal records, tags, progress photos.
- Not known yet: the unit of the time columns (seconds or milliseconds).
