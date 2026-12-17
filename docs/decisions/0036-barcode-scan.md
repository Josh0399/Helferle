# 0036 Barcode scan: read on the device, look up in Open Food Facts only if allowed

Status: accepted
Date: 2026-12-17

## Context
Typing a packaged food into the food database is slow. Open Food Facts (OFF) is a free, open database that knows
most packaged products by their barcode. A lookup sends something off the device, so it needs the user's consent
(principle 1).

## Decision
- The barcode is read from a photo taken with the system camera, like a nutrition label (ADR 0035): no camera
  permission, no live preview. ML Kit `barcode-scanning` 17.3.0, the bundled model (2.4 MB), EAN-13, EAN-8, UPC-A
  and UPC-E. The Google code scanner and the Play services variant are not used: their diagnostics go through Google
  Play services, which the app cannot switch off. The merged manifest has no `backend:` entry, so the ML Kit
  diagnostics of ADR 0028 stay off (checked after adding the library).
- A food can carry its barcode (`food.barcode`, schema v17, `16.sqm`). A scan first looks in the user's own foods:
  a match goes straight to the amount, offline, nothing is sent and no consent is needed.
- Only a barcode that no own food has is looked up, and only with the switch "Look up barcodes online" on the
  dashboard (off by default, confirmation when turned on). The switch lives in `AiSettings` next to `labelAi`: it is
  not about the AI, but like it, it sends something off the device, and that file is already excluded from backups,
  so a consent is never restored onto another phone.
- What is sent: the barcode number in the URL of `GET /api/v2/product/{barcode}.json?fields=...` and a generic
  `User-Agent` (`PersonalFoodTracker/1.0`). No contact data, no device or project name, never the photo. OFF's
  documentation suggests an email in the User-Agent; this is left out on purpose (principle 1).
- The found values go into the new-food form, where the user checks and saves them. Saving stores them in the own
  database with the barcode, so the next scan works offline. The form shows the attribution "Data: Open Food Facts"
  with a link to the product page (ODbL asks for it).
- Like a label scan, the found values replace all four value fields or none, and absurd values (more than 100 g per
  100 g, more than 1000 kcal) are dropped. The same plausibility check as for labels asks the user to look again.
- OFF limits product lookups to 15 per minute and IP. One lookup per scan stays far below that. A busy or
  unreachable service is a message, not an error.
- Without photo access (iOS) there are no barcode buttons.

## Consequences
- Not a live scanner: the user takes a photo and has to hold the code in view. A live preview would need CameraX
  and the camera permission; it can be added later without changing the rest.
- OFF data is crowd-sourced and can be wrong or incomplete. A product without values is saved only if the user
  types them.
- `ReceiptScanner` now has three users (receipts, labels, barcodes). ADR 0035 deferred renaming it until it needed
  more than two; the name is now misleading and a rename is due when it is next touched.