# 0023 Shops: own table, postal code only

Status: accepted
Date: 2026-12-15

## Context
Phase 7 adds shops to the shopping lists. A later step (REWE offers) needs to know which market a list
is for. An exact location (address or map point) would need free text, maps or location permission, and
would store more about the user than the feature needs.

## Decision
- A `shop` table with `id`, `name`, `chain` (stored by code, `rewe` or `other`), an optional
  `postal_code` and the usual sync-ready columns (ADR 0003). Schema v9, migration `8.sqm`.
- A shopping list has an optional `shop_id`. One shop can serve many lists.
- The postal code is optional, and if given it must be exactly 5 digits. No street, no city, no
  coordinates.
- Deleting a shop is a soft delete. The lists keep their `shop_id`, so a restored shop is back on its
  lists. A trashed shop is not shown on a list.
- The AI gets no new tool. The existing `shopping_lists` read tool shows the shop name and postal
  code, so the tool count stays the same (ADR 0022).

## Consequences
- Shops can be reused by later features (prices, offers) without a schema change for the list.
- There is no trash screen for shops: the delete in the shop editor has an undo snackbar only.
- Chains other than REWE are all `other` for now. New chains are one enum entry; old rows keep working.
