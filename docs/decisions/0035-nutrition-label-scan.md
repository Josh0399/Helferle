# 0035 Nutrition labels are read from a photo

Status: accepted
Date: 2026-12-17

## Context
Typing calories and macros off a package is the slow part of the food tracker. The receipt import already has a
camera, on-device OCR and a way to show a picture to the AI.

## Decision
- A Photo button in the food form and in quick add fills in what it finds. Nothing is saved or logged by the scan,
  and a value that is not found stays empty.
- The phone reads first: ML Kit text recognition and a parser for German and English labels, per 100 g or 100 ml.
- The AI is asked only when the phone did not find kcal and all three macros, and only if "Read labels with AI" is
  on (food tracker, off by default) and AI is on with a key. Values from the phone win; the AI fills the gaps.
- What is sent: the label photo, scaled down and encoded anew (no location metadata). Nothing else.
- The photo is deleted after reading.
- Camera and OCR come from `ReceiptScanner`. It keeps its name until it needs more than these two users.

## Consequences
- A wrong digit from OCR looks like a right one, so the user sees every value before saving.
- Labels with only per-portion values are not filled in.
