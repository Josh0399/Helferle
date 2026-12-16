# 0028 ML Kit's diagnostics upload is switched off

Status: accepted
Date: 2026-12-16

## Context
The bundled ML Kit text recognition (ADR 0025) reads images on the device, but it logs usage diagnostics through
`com.google.android.datatransport`, which uploads them to Google. That breaks principle 1: nothing leaves the
device unless the user chooses. Removing the `INTERNET` permission is no option, the opt-in AI needs it.

## Decision
The app manifest removes the only registered transport backend, the `CctBackendFactory` meta-data entry, with
`tools:node="remove"`. In transport-runtime 2.2.6, `DefaultScheduler.schedule` returns with a logged warning when
the backend is not registered, before an event is stored or an upload is scheduled.

## Consequences
- OCR is unaffected. Logcat shows "Transport backend 'cct' is not registered", which is expected.
- Any other library that reports through the Clearcut backend is silenced too. That is intended.
- This relies on a library internal. After an ML Kit upgrade, check that the merged manifest still contains no
  `backend:` entry.
