# 0027 Batch review and remembered receipt aliases

Status: accepted
Date: 2026-12-16

## Context
Importing a month of receipts meant sorting and confirming the same "Milch" on every one of them, with one AI
request per receipt. The same printed names also came back on every later import.

## Decision
- **The user chooses** after several receipts are read: review them together or one by one. Nothing is sent to
  the AI before that choice.
- **A batch asks about a product once.** Lines are grouped by printed name (ignoring case) and unit. A decision
  (bucket, name, group, pack size) counts for every receipt of the batch; each receipt keeps its own prices.
  Lines go to the AI in requests of 50, so an answer fits into the provider's token limit.
- **Every receipt is still saved on its own**, in its own transaction and with the usual duplicate check. A receipt
  that does not add up or has no date starts unticked and is reviewed one by one after the batch.
- **A confirmed decision is remembered** (schema v14, migration `13.sqm`, table `receipt_alias`): tidied, renamed
  and dropped lines are stored by their printed name, in the transaction that stores the receipt's prices. The next
  receipt with that name is filed the same way, also with AI off, and the line is not sent to the AI. Moving a
  remembered line back to "as printed" and saving forgets it. A skipped receipt teaches nothing.
- **A shop is chosen only on a certain match**: exactly one shop with the receipt's postal code. A new branch is
  offered but not selected, and the shop of the previous receipt is not carried over.

## Consequences
- A wrong decision repeats on later receipts until the user takes it back. Remembered lines are marked for that.
- The key is the printed name without the chain. Two chains printing the same abbreviation for different products
  would share a decision.
- Aliases are soft deleted and replaced, never updated in place, which also works on Android 8 (no `UPSERT`).
