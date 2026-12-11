# 0005 UI and AI use the same use cases

Status: accepted
Date: 2026-12-11

## Context
An optional AI chat will read and change data in all modules. If the AI
had its own path to the database, every rule (validation, soft delete,
timestamps) would need to exist twice and could drift apart.

## Decision
Every write and read goes through use case classes in the feature's
`domain` package (for example `TodoUseCases`). The UI and the AI both call
these. Neither touches repositories or SQL directly. Rules live in the use
cases, not in the UI.

## Consequences
- One place for validation and safety rules.
- The AI can never do something the UI could not do.
- Use cases must be small and clear enough to be exposed as AI tools.
- Bulk or destructive actions need their own use cases with explicit
  limits (see ADR 0006).
