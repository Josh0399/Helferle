# 0010 Testing and CI

Status: accepted
Date: 2026-12-11

## Context
The project is built in small steps by one developer. Tests must be fast,
cheap to write and run without a device. CI must stay free.

## Decision
- **Use case tests** run on the JVM host (`androidHostTest`) against a real
  in-memory SQLite database through the real repository. No mocks for the
  database: the SQL is part of what is tested.
- **Pure logic** (formatting, rules) is tested in `commonTest`.
- UI is checked by hand on a device or emulator for now.
- **CI** (GitHub Actions, on push to `master` and on pull requests) runs
  `spotlessCheck`, `:shared:testAndroidHostTest` and
  `:androidApp:assembleDebug`. Merges to `master` go through pull requests
  with green CI.
- iOS is not built in CI yet: macOS runners use far more of the free
  minutes for private repositories.

## Consequences
- Tests are fast and catch real SQL mistakes.
- iOS-only code can break without CI noticing; check it on a Mac before
  iOS work, or add a macOS job when iOS becomes active.
- UI regressions are not caught automatically.
