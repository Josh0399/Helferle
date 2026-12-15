# 0024 Approximate prices from receipts: products, prices, usual product

Status: accepted
Date: 2026-12-15

## Context
Josh wants a price estimate per shopping item and a list total. The REWE API idea was dropped (it needs a
certificate from the REWE app and can break at any time). Instead the prices are learned from the user's own
receipts, per shop. One name ("Milch") has many products and prices, so a single price per name would be wrong.
Design notes and sample data: `docs/ideas/receipt-prices.md`.

## Decision
- Two tables, schema v10 (migration `9.sqm`), sync-ready columns (ADR 0003). `10.sqm` (v11) adds `price.unit`:
  - `product` (`name`, `group_name`). A group is plain text, not a table. All products of one group are
    alternatives for the same item.
  - `price` (`product_id`, optional `shop_id`, `amount_cents`, `bought_on` ISO date, `source` `manual` or
    `receipt`) and `unit` (`pcs`, `kg` or `l`). A price is for one piece or pack, one kg or one litre.
- `shopping_item` gets `product_id` (chosen from the history) and `custom_price_cents` (typed). They exclude
  each other. Items keep their row in the trash, so the choice survives "Shopping done" (ADR 0018).
- The estimate is plain Kotlin (`estimatePrice`), in this order: typed price, chosen product, **usual product**
  of the item's group. Usual = bought most often at the list's shop, price = median of its last 3 prices
  there. Other shops are a fallback marked "other shop". Nothing known gives no price, never a guess.
- An item finds its products with a word matcher: the group first, then product names, then compounds that end
  with a known word ("Vollmilch" ends with "Milch"), then one typo (words of 5+ letters). Plural and case endings are
  cut ("Tomaten" = "Tomate" = "Tomato"). German compounds, umlauts folded, words under 3 letters ignored.
  The group is optional: without one, a product is found by its own name.
- Units are converted in the background. Items stay in pieces by default. An item in g counts as kg and an item in ml
  as litres. A price in the item's unit scales with the amount (500 g at 8,00 € per kg = 4,00 €). A price per piece
  on a kg or L item is used once. A price per kg or L cannot price an item in pieces, so it is skipped.
  A typed price is per piece, kg or litre, whatever the item counts in.
- The list total is the sum of the known estimates plus a count of items without a price.
- Soft delete for products and prices. No AI tool in this step (ADR 0022: the strict-tool limit).

## Consequences
- Prices exist only after the user entered or imported them. Receipt import (OCR) is the next step.
- A kg or L item priced by a per-piece price counts as one pack. That can be off; a per-kg price fixes it.
- Short words can give false matches. The estimate is marked approximate ("≈") in the UI.
