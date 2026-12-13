# 0016 Agent tools, a bounded loop and confirmation cards

Status: accepted
Date: 2026-12-13

## Context
The AI should work across modules (ADR 0005) without becoming expensive,
unpredictable or able to change data behind the user's back (ADR 0006).

## Decision
- **Contract in `core/ai`.** A module offers `AgentTool`s and `ActionHandler`s.
  Only `ClaudeProvider` knows Claude's JSON, only the module tools know the use
  cases, and `AgentRunner` knows neither.
- **Tools never write.** A tool returns data, an error, or an `AgentAction`
  (a change as plain data). There is no commit tool.
- **The app decides**, in `decideAction`: apply in auto mode, otherwise propose.
  Deletes are treated like any other change (ADR 0006, amendment).
- **Bounded loop.** Tool rounds and changes per message are limited. The user can
  set both (defaults 4 and 5).
- **Cards** are chat messages with the change and its state (open, done,
  discarded, undone). The user confirms, discards or undoes there, or confirms
  all open cards of the latest answer.
- **Opt-in in two more steps**, both off by default: access to todos and shopping
  lists, then auto mode. Changing a level switches off what depends on it. When
  a module adds data, access is asked again (new preference key).
- Delete tools take one id and only move to the trash. Hard delete and empty
  trash are not tools.

## Consequences
- A new module needs one tools file and a few lines in `App.kt`; it brings its own
  hint for the system prompt, so `AgentRunner` names no module.
- Adding shopping items is one call and one card for up to 20 items, so a normal
  list does not run into the limit of changes per message.
- Strict tools are limited to 20 per request and 24 optional parameters. Todo and
  shopping use 14 tools; a test guards both limits.
- Cards are a simple record of what the AI changed, but not the audit log
  (CLAUDE.md principle 4), which is still open. Deleting a chat hides them.
- Reads are sent to the model, including todo notes (shortened).
- Fixed multi-step workflows (see `docs/ideas/agent-layer.md`) are not built.
  They can use the same tools later.
