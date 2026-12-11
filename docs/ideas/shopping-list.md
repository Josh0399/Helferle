# Idea: Shopping list

Status: idea, not scheduled. Phase 1 comes after the start screen and menu shell on the roadmap (see `docs/roadmap.md`).
Source: Josh's idea, condensed (2026-12-11).

## Phase 1: basic shopping list
- Same style as the todo list: add, edit, check off, delete to trash, restore, delete forever (with confirmation).
- One list at first. Items have a name; quantity and unit are open (see questions).
- Same rules as the rest of the app: UUID ids, `created_at`, `updated_at`, `deleted_at`, soft delete.

## End vision
1. **Auto-fill from a meal planner.** A future meal planner (cookbook/recipes) adds the ingredients you need for planned meals to the list. The shopping list does not read recipe tables; the planner calls a use case, or the list accepts items via a shared cross-module link (`EntityRef(type, id)`, planned convention, not in code yet).
2. **Separate lists per shop.** One list per store, for example a list for the weekly discount market.
3. **Exact shop location.** A shop has an exact location (address or map point). Open: stored only, or used for navigation later.
4. **Price data.** Fetch prices for items. See the concerns below.

## Design question: share tables with todo?
Josh asked whether lists can use the same tables as todo.

**Recommendation: no. Shopping list gets its own tables, and only generic pieces move to `core`.** Details and decision text: `docs/decisions/0013-shopping-list-own-tables.md` (proposed).

Trade-offs in short:

| | Shared tables with todo | Own tables (recommended) |
|---|---|---|
| Schema | One table with a `type` column and many nullable fields (due date, priority, quantity, shop...) | Each table holds only its own fields |
| Migrations | Every change to one feature touches the other | Independent; ADR 0011 rebuild steps stay local |
| Code | Less code at first | Some code is similar (trash, restore). Duplicate for now |
| Later | Shops, prices and planner links get awkward in a todo table | Clean fit for each feature |

Rule of thumb from ADR 0004: features own their tables. The "rule of three" from principle 2 applies: if a third feature needs the same trash logic, extract it to `core` then.

## Price data: privacy and offline concerns
- Price lookup needs network. That conflicts with "offline-first" for this feature. It must be optional and off by default.
- Sending item names to a price source leaks what is on the shopping list. Ask before any call leaves the device.
- Data source is unknown. Some price APIs or scrapers have terms of use that forbid this. Not verified.
- Cost: unknown until a source is chosen. Must be free (principle 7).
- Safer first step: manual price entry per item and per shop. No network.

## Open questions for Josh
1. Phase 1: do items have quantity and unit, or only a name?
2. Should checked items be removed automatically after a shopping trip, or kept until you clear them?
3. Is one list enough for phase 1, or do you want several lists right away?
4. Shop and location: phase 1, or later with the shop features?
5. Price data: manual entry first, and automatic fetch later? Which shops or sources would you use?
