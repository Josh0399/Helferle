# 0026 The AI sorts receipt lines, the user confirms; pack size per product

Status: accepted
Date: 2026-12-15

## Context
Imported receipt lines carry printed names ("Skyr Nat 450g", "Bio Zitronen") that make poor product names, and
the price book needs a group and, for piece prices, a pack size to compare with kg and L prices. Doing this by
hand for 15 to 30 lines per receipt is too much work. Claude can do it, but nothing may leave the device without
the user's choice (principle 1), and the AI never writes (principle 3).

## Decision
- **Opt-in**: the sorting runs only when the AI switch is on and a key exists (the same settings as the chat).
  Otherwise every line starts as "Save as printed" and nothing is said or sent.
- **What is sent**: the printed line names, the unit, the price in cents and the user's existing group names.
  Not the date, the shop, the postal code, the total or the image. One request per receipt, Haiku 5.5, one
  strict tool `sort_receipt_lines` that is forced with `tool_choice` (checked in the API docs on 2026-12-15:
  `strict: true` is available on every model, a forced tool is `{"type":"tool","name":...}`).
- **Three buckets** per line: *save as printed*, *tidy* (clean name, group, optional pack size) and *don't save*.
  The AI only proposes. The user can move every line between the buckets and edit a tidied line. Nothing is saved
  before the user presses Save. Saving goes through the normal `ImportReceipt` use case.
- **Failure is harmless**: an error, no connection or an unreadable answer leaves all lines as printed and shows
  one short note. A proposal is applied only to lines nobody has touched, so it never overwrites a change.
- **Pack size** (schema v13, migration `12.sqm`): `product.pack_amount` (REAL) and `product.pack_unit` ("g" or
  "ml"), both optional. It converts a piece price to a kg or L price and back (2,29 € for 450 g = 5,09 € per kg).
  A pack size is stored on import only if the product has none, and is never overwritten by an import.
- **A name is one product**: new prices reuse the active product with the same name whatever its group. The
  price sheet lists a name once with all its prices.

## Consequences
- The AI can propose a wrong name, group or pack size. That is why the user confirms, and the proposal is visible
  next to the printed name ("was: ...").
- A receipt costs well under one cent with Haiku. The AI chat key and its on/off switch are reused, so there is
  no new setting.
- The pack size is only as good as what is printed or known. The AI is told never to guess it.
