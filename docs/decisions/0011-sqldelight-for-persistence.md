# 0011 SQLDelight for persistence

Status: accepted
Date: 2026-12-11

## Context
ADR 0002 puts all data in one SQLite file. The app needs a database layer
that works on Android and iOS from shared Kotlin code. Options were
SQLDelight, Room (Kotlin Multiplatform since 2.7) and raw SQL with a
thin wrapper.

## Decision
Use SQLDelight. Queries are written as plain SQL in `.sq` files per
feature; SQLDelight generates type-safe Kotlin from them and checks the
SQL at build time. Repositories wrap the generated queries and map rows
to domain models, so no generated type leaks into `domain` or `ui`.

Schema changes:
- `.sq` files always describe the current schema.
- Every change to an existing table gets a numbered migration in
  `shared/src/commonMain/sqldelight/migrations/<from-version>.sqm`
  and a test that migrates a database with data in it.
- Older Android SQLite cannot drop columns, so such changes rebuild the
  table (create new, copy, drop, rename).

## Consequences
- SQL stays visible and reviewable, similar to MyBatis or Spring JDBC
  with named queries rather than JPA.
- Mistakes in queries fail the build, not the app.
- Migrations are written by hand; there is no automatic schema diffing.
