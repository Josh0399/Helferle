# 0004 Feature packages in the shared module

Status: accepted
Date: 2026-12-11

## Context
The app will have several modules (todos, calendar, shopping, cookbook,
food, workouts, AI chat). Each could be its own Gradle module, but that
adds build setup and boilerplate long before it pays off.

## Decision
All features live in the `shared` Gradle module, one package per feature:
`dev.josh.helferle.feature.<name>` with `domain`, `data` and `ui`
sub-packages. Cross-cutting code lives in `dev.josh.helferle.core`.
A feature may depend on `core`, never on another feature's `data` or `ui`.

## Consequences
- One module, simple build, fast to start.
- Package boundaries are kept by convention, not enforced by Gradle.
- A feature can later move into its own Gradle module when build times or
  team size force it; the package layout already matches that split.
