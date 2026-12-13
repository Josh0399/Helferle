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
  Deletes are always proposed. At most 5 changes per message.
- **Bounded loop.** At most 4 rounds of tool calls per message.
- **Cards** are chat messages with the change and its state (open, done,
  discarded, undone). The user confirms, discards or undoes there.
- **Opt-in in two more steps**, both off by default: access to todos, then auto
  mode. Switching a level off switches off what depends on it.
- No bulk deletes: delete tools take one id. Hard delete and empty trash are
  not tools.

## Consequences
- A new module needs one tools file and one line in `App.kt`.
- Cards are a simple record of what the AI changed, but not the audit log
  (CLAUDE.md principle 4), which is still open. Deleting a chat hides them.
- Reads are sent to the model, including todo notes (shortened).
- Fixed multi-step workflows (see `docs/ideas/agent-layer.md`) are not built.
  They can use the same tools later.
