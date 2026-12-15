# 0024 Approximate prices from receipts: products, prices, usual product

Status: accepted
Date: 2026-12-15

## Context
Josh wants a price estimate per shopping item and a list total. The REWE API idea was dropped (it needs a
certificate from the REWE app and can break at any time). Instead the prices are learned from the user's own
receipts, per shop. One name ("Milch") has many products and prices, so a single price per name would be wrong.
Design notes and sample data: `docs/ideas/receipt-prices.md`.

## Decision
- Two tables, schema v10, migration `9.sqm`, sync-ready columns (ADR 0003):
  - `product` (`name`, `group_name`). A group is plain text, not a table. All products of one group are
    alternatives for the same item.
  - `price` (`product_id`, optional `shop_id`, `amount_cents`, `bought_on` ISO date, `source` `manual` or
    `receipt`). A price is for one piece or pack.
- `shopping_item` gets `product_id` (chosen from the history) and `custom_price_cents` (typed). They exclude
  each other. Items keep their row in the trash, so the choice survives "Shopping done" (ADR 0018).
- The estimate is plain Kotlin (`estimatePrice`), in this order: typed price, chosen product, **usual product**
  of the item's group. Usual = bought most often at the list's shop, price = median of its last 3 prices
  there. Other shops are a fallback marked "other shop". Nothing known gives no price, never a guess.
- An item finds its group with a word matcher: the group first, then product names, then compounds that end
  with a known word ("Vollmilch" ends with "Milch"). German compounds, umlauts folded, words under 3 letters ignored.
- Prices count per piece or pack: the line price is price x quantity for `pcs` and `pack`. For `g`, `kg`,
  `ml` and `l` the quantity says how much, so the price is used once. This is simple on purpose.
- The list total is the sum of the known estimates plus a count of items without a price.
- Soft delete for products and prices. No AI tool in this step (ADR 0022: the strict-tool limit).

## Consequences
- Prices exist only after the user entered or imported them. Receipt import (OCR) is the next step.
- A weighted item (500 g of cheese) gets the pack price once. That can be off. Per-kg prices need a unit on
  the price; add it when a second case needs it.
- Short words can give false matches. The estimate is marked approximate ("≈") in the UI.
