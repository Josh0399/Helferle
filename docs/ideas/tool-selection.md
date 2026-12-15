# Idea: tool selection and AI cost control

Status: **partly superseded by ADR 0022.** Condensed on 2026-12-15 from a design talk.
Related: ADR 0005, 0006, 0016, 0022, `docs/ideas/agent-layer.md`.

## What ADR 0022 already solved
- The 20 strict-tool limit per request: all tools of the allowed modules are sent as `defer_loading`,
  and the small `open_modules` tool makes a module's tools visible on demand.
- A separate "module selector" call (stage 1) and one phase per module are **not needed**: the main
  model picks the module itself. A selector would add a model call to every message, and the chat
  already feels slow. Revisit only if the 20-tool limit comes back.
- The round cap is already a setting (`AiSettings.maxToolRounds`, range `TOOL_ROUNDS_RANGE = 1..8`).

## Still open (worth doing)
- **Cost budget per message**, not only a round cap. Every round resends history and schemas.
- **Stop on repeats:** end the loop and report when the same tool call with the same input repeats.
- **Dependent writes need auto mode.** In non-auto mode a write is only a proposal card, so a later
  step cannot use its result (for example the id of a todo that does not exist yet). Independent
  proposals are fine. Reads should come before writes where possible.
- **Group size:** about 6 to 8 tools per module. Strict mode for writes only, where a wrong field
  does real damage. Reads stay non-strict: use cases validate and `ToolOutcome.Error` lets the model
  correct itself.
- **Caching:** the tool list is fixed within a turn, so the prefix is stable. Check the provider's
  current caching docs before the cost step.

## Open questions
- Does the confirmation flow need a "pending result" concept for dependent writes?
- Escalation (`request_tools(module)`) is not needed while `open_modules` exists.
