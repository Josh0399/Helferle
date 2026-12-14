# 0022 The AI loads a module's tools only when a message needs them

Status: accepted
Date: 2026-12-14

## Context
Every tool definition costs tokens on every request, and strict mode allows 20 strict tools
(ADR 0016). Todo and shopping already use 14, and the workouts add 5.

## Decision
- A module (`AgentModule`) brings its tools, handlers, prompt hint and its own consent check.
- All tools of the allowed modules are sent with every request, marked `defer_loading`. One small
  tool, `open_modules`, returns `tool_reference` blocks, which makes a module's tools visible to the
  model. The tool list never changes within a turn, so earlier thinking stays valid.
- Opening a module is not counted as a tool round.
- Read-only tools (workouts) are not strict. A wrong input only gets an error back.
- Workouts have their own consent, off by default, separate from todos and shopping lists.

## Consequences
- A plain chat message pays only for the small opening tool and one line per module.
- A message that needs data takes one more model call, to open the module.
- The chat history holds only text, so each new message opens its modules again.
- A module without consent is not sent at all.
