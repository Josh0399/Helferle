# 0006 AI is optional and off by default

Status: accepted
Date: 2026-12-11

## Context
Privacy and offline use are core goals (ADR 0002). An AI chat is useful,
but most AI services run in the cloud and would receive personal data.

## Decision
The app works fully without AI. The AI chat is off by default and only
starts after the user turns it on and chooses a provider. Before data is
sent anywhere, the user is told what is sent and where.
The AI only acts through use cases (ADR 0005) and follows these rules:
- Deletes are soft deletes only (ADR 0003), so they can be undone.
- Destructive actions need a confirmation from the user.
- No bulk deletes by the AI.

## Consequences
- No AI code path runs unless the user opted in.
- Every AI action is reversible or confirmed.
- Provider choice and API keys are user settings, never part of the repo.
