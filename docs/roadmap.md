# Roadmap

Order of phases. Each phase is one small, shippable step. Sizes are not estimated yet.

1. **Todo (done).** Add, edit, complete, due date and time, priority, trash with restore. Merged in PR #6.
2. **Start screen and menu shell (done).** Chat-style start screen (stub, no AI yet) and the fan menu (bottom right). ADR 0014.
3. **Shopping list, basic (done).** Own tables (ADR 0013). Idea: `docs/ideas/shopping-list.md`.
4. **AI interface (done).** Connect Claude first, then the chat. Off by default (ADR 0006). Idea and open questions: `docs/ideas/agent-layer.md`.
   - 4a (done). Connect Claude: `LlmProvider` interface, API key entered in settings and stored on the device only (ADR 0015). Test with a separate test account. No key in the repo.
   - 4b (done). The chat works with the modules (ADR 0016). Tools call the same use cases as the UI (ADR 0005). Todo first, then shopping. The user confirms every change, or turns on auto mode.
   - Definition of done (4b): AI off by default; user can switch it on and see what is sent; a todo or shopping change proposed by the AI is saved only after the user confirms, unless auto mode is on; no AI hard deletes; unit tests for tool calls with a fake provider.
5. **Bugfixes and improvements (done, device testing open).** Small window before the next feature: render Markdown in the
   chat, copy messages as raw text, send better history to the AI, show large amounts in kg and L,
   todos grouped by priority, drag and drop reordering for todos and shopping items, a chat input
   that fits longer messages.
   Details: `docs/ideas/fixes-window.md`.
6. **Workouts.** Bring in the data of the old workout app, mainly workouts and notes. Editable, not
   read-only. Idea: `docs/ideas/workout-import.md`.
   - 6a (built, device testing open). Tables and import of a Strive backup (ADR 0021).
   - 6b. Browse and search workouts and notes; add, edit and trash notes.
   - 6c. Create and edit workouts, sets and own exercises.
   - 6d. Routines and plans (also "routine from this workout").
   - 6e. AI access: only the tools of the modules a message needs, workout tools, own consent.
7. **Later shopping extensions.**
   - Meal planner link: list fills from planned meals.
   - Shops and locations: one list per shop, exact location.
   - Prices: manual first, optional fetch later (privacy and legal concerns in the agent-layer idea doc).
8. **Cookbook.** Until then, recipes with estimated calories come from the chat, without saving them.
9. **Food tracker.**
10. **Calendar.** Moved to the end on 2026-12-13.

Not scheduled: sync (file-based first, ADR 0008), encryption (postponed, ADR 0007), audit log (open question in the state doc).
