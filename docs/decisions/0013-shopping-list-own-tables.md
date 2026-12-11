# 0013 Shopping list uses its own tables

Status: proposed
Date: 2026-12-11

## Context
The shopping list is planned as the next module, in the same style as
todo. Josh asked whether it can share the tables of the todo module.
Todo has due dates, priority and trash rules. A shopping list will add
quantity, unit, shops, locations and prices later. Shared tables would
mix these fields and couple the two features' migrations (ADR 0011).
ADR 0004 says a feature may depend on `core` but not on another
feature's `data` or `ui`. Principle 2 says to add structure only when a
second use forces it.

## Decision (proposed)
- The shopping list gets its own tables (`shopping_list`, `shopping_item`,
  and later `shop`) in its own feature package `feature/shopping`.
- Only generic pieces go to `core`: id generator, time provider,
  and the sync-ready column conventions (ADR 0003).
- Trash and restore logic is copied for now. Extract it to `core` when a
  third feature needs the same logic.
- Links to other modules (for example a meal planned from the cookbook)
  use `EntityRef(type, id)` and never a foreign key into another
  feature's table.

## Consequences
- Each feature can change its schema without touching the other.
- Some code is duplicated for a while.
- Shared "list" structure is not designed up front. It may never be needed.

## Alternatives considered
- One shared `list_item` table with a `type` column: fewer tables, but
  nullable columns for every feature and coupled migrations.
- Generic "list" feature used by todo and shopping: premature abstraction
  for two features (principle 2).
