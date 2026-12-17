# 0034 Food tracker: own foods and diary entries with their own values

Status: accepted
Date: 2026-12-17

## Context
The weekly meal plan (8c) was dropped for a simple calorie tracker: log food per day and meal, see calories and
macros per day, week and month. Barcode scanning and an online food database come later (9b).

## Decision
- Three tables (schema v16): `food` (the user's own foods, values per 100 g or 100 ml), `food_entry` (one logged
  line of a day) and `food_goal` (one row with the optional daily goals).
- An entry stores its own name, kcal and macros. Editing or deleting a food or recipe never changes past days.
- An entry links to where it came from with `source_type` and `source_id` (`food` or `recipe`), without a foreign
  key (ADR 0013). The link is only used for convenience, such as the last amount used.
- Changing the amount of an entry scales its stored values. It does not read the source again.
- Values estimated by the AI are marked (`estimated`) and shown with "~".
- Totals, averages and top foods are computed in plain Kotlin from the entries of a date range. Averages only
  count days with at least one entry.
- Goals live in the database, so they are part of a backup and a later sync.
- `food_goal` is an exception to the sync-ready schema: it is a singleton with the fixed id `daily`, only
  `updated_at`, and no `created_at` or `deleted_at`. Every device means the same row, so a random id would create
  duplicates on sync, and clearing a goal is an update. A later sync merges it by `updated_at`.
- The AI module `food` has its own switch, off by default. Recipes can only be logged by the AI while it may read
  the cookbook.

## Consequences
- A wrong value in a food has to be corrected in entries that were already logged, one by one.
- A month is at most a few hundred rows, so no aggregate tables or SQL sums are needed.
