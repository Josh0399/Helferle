# Idea: approximate prices from receipts

Status: built on `feature/receipt-import` (P1 and P2, roadmap phase 7b; ADR 0024, 0025, 0026). Source: Josh (2026-12-15). Replaces the REWE API idea.

## Goal
Show an approximate price per shopping item and a list total. The prices come from the user's own
receipts (Bons) of the shop the list belongs to. Nothing leaves the device (principle 1).

## The problem: one name, many prices
Real Lidl receipts (33 of them, 2026) show three causes:
1. **Different products under one name.** "Milch" is 1,5 % or 3,8 %, organic or not. "Skyr Natur" is three products
   at 1,19 €, 1,49 € and 2,29 €.
2. **Different packs or units.** One bottle of Spezi 1,09 €, a crate 7,99 €. Zucchini per piece or per kg.
3. **Different shops and times.** Offers, coupons (`Preisvorteil`, `Lidl Plus Rabatt`) and slow price changes.
Some prices are very stable (the 3,8 % milk cost 1,35 € on all 17 trips), so a recent median works well.

## Design
- **Product** (name as printed or typed) belongs to a **group** (text, e.g. "Milch"). A group is not a table.
  Items are linked to a group with the word matcher (German compounds, umlauts, at least 3 letters).
- **Price** = product, shop (optional), amount in cents, date, source (`manual` or `receipt`).
- **Estimate for an item**, in this order:
  1. a price the user typed for this item,
  2. the product the user chose from the history,
  3. the **usual product** of the item's group: the one bought most often at this shop, price = median of its last 3.
  The shop's own prices come first. Other shops are a fallback, marked "other shop". Nothing known gives no price.
- Never guess silently. The total shows the known sum and how many items have no price.
- The item row shows "≈ 1,15 €". A tap opens a sheet with: automatic, history of the group (product, shop, price, date),
  type a price, new product.
- Discount lines lower the item above them. `Pfand` lines are not products. A deposit return is negative.

## Receipt import (P2)
- Lidl Plus receipts are clean monospaced screenshots. On-device text recognition (ML Kit, to verify) reads them.
- Parser rules: `name ... amount TAX`, multi-buy `1,49 x 2 2,98`, weighted `0,452 kg x 1,29 EUR/kg`,
  discount lines, `Pfand`, `zu zahlen`, date `dd.MM.yy HH:mm`, branch from the postal code.
- **Check:** the sum of the lines must equal `zu zahlen`. This held on all 33 samples and catches OCR errors.
- Review screen: fix or skip a line before saving. A fix is remembered as an alias. Duplicates are found by
  shop + date + total.
- Personal data never goes into the repo. Test samples are anonymised (no card digits, TSE or ID numbers, no address).

## Built after the first device test (2026-12-15)
- Reading in tiles and by word, so tall screenshots are read correctly (all 33 receipts balance).
- Shop from the receipt: a new shop is proposed from postal code and city, created on save, once per batch.
- Pack size per product (g or ml): a piece price becomes a kg or L price and back. The AI fills it from the printed name, the user can change it (review dialog and Products screen).
- AI pre-sort (opt-in, ADR 0026): as printed / tidied / don't save, the user confirms.
- A name is one product. The price sheet shows "Automatic" and "Manual…".
- Products screen: groups, shops, edit, delete with undo.

## Built on `feature/receipt-batch` (2026-12-16, ADR 0027)
- Several receipts can be reviewed together; a decision counts per product.
- Aliases: tidied, renamed and dropped lines are remembered by their printed name.
- P3, first step: photo of a paper receipt (system camera), same OCR and review. Lidl parser for receipts that
  total with "zu zahlen", a generic parser for the rest.

## Later (P3)
Better results on photos: straighten tilted receipts, the Edeka layout with the quantity on its own rows.

## Not doing
Any REWE API, certificates or online offer feeds. Claude vision for receipts (cloud, not chosen).
A new AI tool in P1 (idea only: a read tool `shopping_prices`, see ADR 0022 for the tool limit).
