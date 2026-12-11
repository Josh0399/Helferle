# 0012 Manual dependency wiring, no DI framework yet

Status: accepted
Date: 2026-12-11

## Context
Classes get their dependencies through constructors (repositories, use
cases, ViewModels). A DI framework such as Koin would create and connect
them automatically, but adds a library, setup code and a layer of magic
while the app has only one feature.

## Decision
Wire dependencies by hand in `App.kt`, the composition root, like a
small hand-written Spring `@Configuration`. Constructor injection is used
everywhere, so every class stays testable without a framework. Platform
entry points (`MainActivity`, `MainViewController`) only create the
database and call `App`.

Revisit when wiring in `App.kt` becomes repetitive, for example when the
second or third feature module is added or the AI needs the same use
cases.

## Consequences
- No extra dependency; all wiring is plain Kotlin and easy to follow.
- Switching to Koin later only touches the composition root, because
  classes already use constructor injection.
- `App.kt` grows with each feature until that switch happens.
