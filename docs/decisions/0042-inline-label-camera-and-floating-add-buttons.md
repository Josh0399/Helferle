# 0042 The label camera sits inside the form, and New food and Quick add float

Status: accepted
Date: 2026-12-19

## Context
After the first device test of the live camera (ADR 0040), Josh asked for a cleaner Add sheet: the label camera should
open where the values are, the barcode button should sit at the top of the New food form, and New food and Quick add
should not get lost below a long result list.

## Decision
- **The label scan is a camera window in the form.** The camera icon sits at the right end of the kcal field. A tap
  swaps the kcal, protein, carbs and fat fields for a camera window (168 dp high, with a close button) and a
  "Take photo" button below it. After the shutter the window closes, the photo is read like before
  (`LabelScanViewModel`, `ReadLabel`) and the fields are filled. The same block, `NutritionFields`, is used by New food,
  Edit food and Quick add. This replaces the full screen label camera of ADR 0040; the barcode camera stays full screen.
- `ReceiptScanner` gets `hasInlineLabelCamera` and `LabelCameraWindow(...)`; `rememberLiveLabel` is removed. Where there
  is no window (iOS, not built), the icon opens the camera app as before.
- The camera permission is asked when the window opens. If it is refused, the camera app opens instead.
- **The barcode button moves to the title row** of the food form ("New food" / "Edit food"), on the right.
- **New food and Quick add are floating buttons** in the search step, over the list, in the bottom right corner of the
  sheet. The list has room below, so the last result is not covered. They are only shown in the search step.

## Consequences
- The camera window is cropped to a wide strip; the photo is the full frame. Hold the label so it fills the strip.
- Turning the phone while the window is open keeps it open (the state is saved), and the camera starts again.
- The sheet is not scrollable behind the floating buttons while the keyboard is open: they follow the keyboard.
