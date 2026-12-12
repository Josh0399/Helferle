# 0016 Agent tools and fixed multi-step workflows

Status: proposed
Date: 2026-12-12

## Context
The AI should work across modules (ADR 0005) and do multi-step tasks, but
cost and safety matter (ADR 0006). A free-running agent that calls tools in
any order is hard to predict, expensive, and risky when it can change data.

## Proposed decision
- The model only calls typed Kotlin tools. Each tool calls a use case; the
  model never reaches the database or repository directly.
- Each module offers `getSummary`, `search`, `createDraft` and `commit`.
  Only the UI's confirm action can call `commit`; the model can create drafts.
- Multi-step work runs as a fixed sequence of steps, not an open-ended loop.
  The model is asked a question at each step; Kotlin collects the data.
- Destructive changes stay soft delete with confirmation (ADR 0006).

## Open
- Exact tool signatures per module (decide when the first module is built).
- Whether drafts are stored in the DB or kept in memory until confirmed.
- Relation to the audit log (CLAUDE.md principle 4), which is not built yet.
