# 0014 Hand-written navigation, no navigation library yet

Status: accepted
Date: 2026-12-11

## Context
Phase 2 of the roadmap adds a start screen and a menu that opens tool
screens (todo now, shopping and more later). The app needs a back stack,
the system back button, and a stack that survives rotation.
Libraries exist for this (JetBrains `navigation-compose`, Navigation 3),
but they bring new dependencies, setup (type-safe routes need
kotlinx-serialization) and concepts, while the app has only a few flat
screens.

## Decision
- Routes are a `sealed interface Route` in `core/navigation`. Each route
  encodes to a short string and decodes back; unknown strings fall back
  to the start screen.
- `Navigator` holds the back stack as Compose state and is saved with
  `rememberSaveable` as a list of route strings. The start screen is
  always at the bottom of the stack.
- The system back button uses `NavigationBackHandler` from
  `org.jetbrains.androidx.navigationevent:navigationevent-compose`
  (the version Compose UI 1.13 already uses). The older `BackHandler`
  from `ui-backhandler` is deprecated.
- `App.kt` picks the screen with `when (navigator.current)`, like a small
  hand-written router.

Revisit when we need deep links, nested graphs, screen transition
animations or results passed between screens.

## Consequences
- No new navigation library; the whole mechanism is about 60 lines and
  covered by unit tests.
- Every new screen needs a route, an encode/decode entry and a branch in
  `App.kt`.
- ViewModels are scoped to the activity, not to a screen, so they live
  until the app closes. Fine for a handful of screens; a library would
  give per-screen scoping.
