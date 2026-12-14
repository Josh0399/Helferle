# Workouts (import, overview and AI access built)

Written down on 2026-12-13, decided on 2026-12-14. Import: ADR 0021. Phases: `docs/roadmap.md`.

## Wish
- Pick a database file from the existing workout app (ADR 0002) in Helferle.
- It is processed once, so workouts are easy to search, in the app and by the AI.
- **Notes and workouts are the most important things to extract.**
- The AI can do with them whatever the app can.
- A database file can be uploaded again later.

## Decided on 2026-12-14
- Uploading again: the file wins for imported rows; what was trashed in Helferle stays trashed.
- For now no browsing and no editing: an overview, and the AI can read everything.
- Later ideas: browse and search, edit workouts, own routines, plans and exercises.
- The notes are mostly BJJ training notes and are worth extracting content from later.

## Open questions
- Export back to the old app?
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
- Times are epoch seconds. Distances have no clear unit (small and large numbers, all marked metric).
