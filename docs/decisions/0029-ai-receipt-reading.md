# 0029 A receipt picture can be read by the AI, opt-in per import

Status: accepted
Date: 2026-12-16

## Context
On-device text recognition with our parsers (ADR 0025, 0027) reads Lidl Plus screenshots well and paper receipts of
other shops only partly. Claude reads the same pictures much better, but that means sending the picture off the device,
which ADR 0025 ruled out. Principle 1 allows it only when the user chooses.

## Decision
- The import screen has a switch "Analyze with AI". It is off every time the screen is opened and can only be switched
  on when AI is enabled and a key exists.
- With the switch on, each picture goes to Claude with the user's key: scaled to at most 1280 px width, cut into slices
  of at most 2400 px, encoded anew as JPEG (so no EXIF data such as the location is sent). The screen says that the
  whole picture is sent.
- The answer is mapped to the same `ParsedReceipt` the parsers return. Review, balance check, aliases and saving do not
  know where a receipt came from. The model is told to report the printed total and never to calculate it, so the
  balance check stays a real check.
- For a single picture the same request also files every line (keep, tidy or drop, with name, group and pack size), so
  the user's group names go with the picture. Remembered aliases still win; lines that come back unfiled go to the
  tidier of ADR 0026.
- Several pictures are only read, three requests at a time, and then tidied with the bundled request of ADR 0027.
  Filing inside every request made the answers much longer and asked about the same product once per receipt.
- If the AI fails or finds no products, that picture is read on the device and the review says why.

## Consequences
- Without the switch nothing changes: the picture stays on the device.
- A picture can show more than prices (card digits, loyalty number). It is not redacted.
- One request per picture, paid with the user's key.
