# 0013 Shopping list uses its own tables

Status: accepted
Date: 2026-12-11

## Context
The shopping list is the next module after todo and follows the same style.
Josh asked whether it could share the todo module's tables.
Todo has due dates, priority and trash rules. The shopping list has a
quantity and a unit now, and will add shops, locations and prices later.
Shared tables would mix these fields and couple the two features'
migrations (ADR 0011). ADR 0004 says a feature may depend on `core`, but
not on another feature's `data` or `ui`. Principle 2 says to add structure
only when a second use forces it.

## Decision
- The shopping list gets its own tables in its own feature package,
  `feature/shopping`:
  - `shopping_list`
  - `shopping_item`, which holds the name, a quantity (REAL, default 1)
    and a unit code (TEXT, default `pcs`)
  - a `shop` table later
- Several lists are supported from the start (schema version 3,
  migration `2.sqm`).
- Checked items stay on the list ("In cart"). "Shopping done" clears the
  list: it soft-deletes all items of that list, checked or not, in a single
  step, and can be undone. If unchecked items would go too, the UI asks
  first. It is a bulk action, so it is UI-only and never exposed to the AI
  (ADR 0006).
- Deleting a list is a soft delete, and its items stay attached.
  "Delete forever" removes a trashed list together with its items.
- `shopping_item.list_id` references `shopping_list`. That is fine,
  because both tables belong to the same feature.
- Only generic pieces go to `core`:
  - the id generator
  - the time provider
  - the sync-ready column conventions (ADR 0003)
- Trash and restore *logic* is copied per feature for now. Move it to
  `core` when a third feature needs the same logic.
- Shared *UI* pieces moved to `core/ui`, because todo items, shopping
  items and shopping lists already use them: `SwipeToTrashBox`,
  `TrashSheet` and `ConfirmDeleteDialog`.
- Links to other modules, such as a meal planned from the cookbook, use
  `EntityRef(type, id)` and never a foreign key into another feature's
  table.

## Consequences
- Each feature can change its schema without touching the other.
- Some domain and data code is duplicated for a while.
- A shared "list" structure is not designed up front, and may never be
  needed.

## Alternatives considered
- One shared `list_item` table with a `type` column: fewer tables, but a
  nullable column for every feature and coupled migrations.
- A generic "list" feature used by both todo and shopping: a premature
  abstraction for two features (principle 2).
