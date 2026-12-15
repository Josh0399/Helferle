# 0025 Receipt import: on-device OCR, parser, review before saving

Status: accepted
Date: 2026-12-15

## Context
Prices come from the user's own receipts (ADR 0024). Lidl Plus receipts are clean monospaced screenshots.
33 real receipts were read by hand for the design: on all of them the lines, discounts and deposit add up to the
printed total ("zu zahlen"). Nothing may leave the device (principle 1).

## Decision
- **OCR on the device**: ML Kit text recognition, bundled Latin model (`com.google.mlkit:text-recognition`
  16.0.1, checked in the ML Kit docs on 2026-12-15). Bundled, not the Play services version, so it works offline
  and nothing is downloaded. Costs about 4 MB in the app. The OCR adapter (AndroidReceiptScanner) joins
  words at the same height into rows (joinRows). iOS has no scanner yet.
- **Parser in plain Kotlin** (`parseLidlReceipt`), tested with real receipt text. Input is the text rows top to
  bottom, one row per printed line (the OCR step joins words that sit on the same height). It reads price rows,
  multi-buys (`1,49 x 2 2,98`), weighed rows (`0,452 kg x 1,29 EUR/kg`, stored as a price per kg), discount rows
  (they lower the line above, the regular price is stored), deposit rows (not products), the total, the date and
  the postal code.
- **The check**: all lines plus the deposit must equal the printed total (`balanced`). If not, the review
  screen warns and shows what is missing. Wrong guesses never land silently: only rows the user confirmed
  are saved.
- **Storage**: a `receipt` table (shop, day, total, sync-ready columns), schema v12, migration `11.sqm`.
  `price.receipt_id` points to it. Only the shop, day and total are kept: no card digits, no transaction
  numbers, no branch address, no raw OCR text.
- **Duplicates**: a receipt with the same shop, day and total is refused (`ReceiptImportResult.Duplicate`),
  so importing the same screenshot twice changes nothing.
- **Several screenshots at once**: all are read first, then each receipt is reviewed on its own and saved or skipped.
  The shop chosen last is kept for the next receipt. Nothing is saved without a review, even in a batch.
- The AI gets no receipt tool (ADR 0022 tool limit).

## Consequences
- Other chains need their own small parser (paper receipts, later). The model and the import stay the same.
- OCR can misread digits. The total check catches most of it, and the review screen lets the user fix a line.
- Receipt screenshots and their text are personal data: tests use made-up address and no card data.
