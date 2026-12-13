# Roadmap

Order of phases. Each phase is one small, shippable step. Sizes are not estimated yet.

1. **Todo (done).** Add, edit, complete, due date and time, priority, trash with restore. Merged in PR #6.
2. **Start screen and menu shell (done).** Chat-style start screen (stub, no AI yet) and the fan menu (bottom right). ADR 0014.
3. **Shopping list, basic (done).** Own tables (ADR 0013). Idea: `docs/ideas/shopping-list.md`.
4. **AI interface (next).** Connect Claude first, then the chat. Off by default (ADR 0006). Idea and open questions: `docs/ideas/agent-layer.md`.
   - 4a (implemented, manual testing pending). Connect Claude: `LlmProvider` interface, API key entered in settings and stored on the device only (ADR 0015). Test with a separate test account. No key in the repo.
   - 4b. Chat implementation: replaces the start screen stub. Tools call the same use cases as the UI (ADR 0005). Start with todo and shopping only: `getSummary`, `search`, `createDraft`, `commit` (proposed ADR 0016). The user confirms every change.
   - Definition of done (4b): AI off by default; user can switch it on and see what is sent; a todo or shopping change proposed by the AI is saved only after the user confirms; no AI bulk deletes; unit tests for tool calls with a fake provider.
5. **Calendar.** Added to the menu from phase 2.
6. **Later shopping extensions.**
   - Meal planner link: list fills from planned meals.
   - Shops and locations: one list per shop, exact location.
   - Prices: manual first, optional fetch later (privacy and legal concerns in the agent-layer idea doc).
7. **Workout import.**
8. **Cookbook.**
9. **Food tracker.**

Not scheduled: sync (file-based first, ADR 0008), encryption (postponed, ADR 0007), audit log (open question in the state doc).
