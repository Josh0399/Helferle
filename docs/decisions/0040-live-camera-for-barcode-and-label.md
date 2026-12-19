# 0040 A live camera in the app for barcodes and labels

Status: accepted
Date: 2026-12-19

## Context
Barcode scan (ADR 0036) and the nutrition label scan (ADR 0035) used the system camera: tap, the camera app opens,
take a photo, come back, wait for the reading. Josh wants it like in MyFitnessPal: a camera view inside the app that
takes the barcode as soon as it sees it, with no photo button.

## Decision
- **CameraX 1.7.0** (`camera-core`, `-camera2`, `-lifecycle`, `-view`), the latest stable version on 2026-12-19. Not
  `camera-mlkit-vision`: the analyzer is about 30 lines against the bundled ML Kit barcode model that is in the app
  already (ADR 0036), so no other ML Kit artifact comes along. The merged manifest was checked: still no
  `backend:` entry (ADR 0028).
- **Barcode:** a full screen dialog shows the live picture. Every frame (newest only, older ones are dropped) goes to
  the bundled barcode scanner. The first code of 8 to 14 digits ends the view and is used at once, like a typed
  number. No photo is taken or stored.
- **Label:** the same view with a "Take photo" button. The photo is a file in the cache that goes through the same
  reading and the same `release` as one from the camera app, so ADR 0035 is unchanged.
- **Receipts and recipe photos keep the system camera** (a receipt is a long page that the camera app handles
  better, and that flow has its preview and zoom).
- **Permission:** `CAMERA`, asked when the live camera is opened the first time. If the user refuses, the system camera
  path is used, so the scan always works. `uses-feature camera` is not required.
- The platform part is two functions of `ReceiptScanner` (`rememberLiveBarcode`, `rememberLiveLabel`) that return
  null where there is no live camera. iOS has no scanner yet.
- The camera is bound to the activity's lifecycle while the dialog is open and released when it closes.

## Consequences
- The app now declares the camera permission. Nothing is recorded: frames are only read in memory.
- The view has no torch button, no focus tap and no frame to aim in. Add them if a dark kitchen needs it.
- Only EAN-13, EAN-8, UPC-A and UPC-E are read, as before. QR codes and 14-digit ITF codes are not.
- CameraX cannot be tested on the host; only the barcode rule (`isBarcodeNumber`) has a unit test.
