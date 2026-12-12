# Roadmap

Order of phases. Each phase is one small, shippable step. Sizes are not estimated yet.

1. **Todo (done).** Add, edit, complete, due date and time, priority, trash with restore. Merged in PR #6.
2. **Start screen and menu shell (done, branch `feature/start-screen-menu`).** An AI-style text prompt as the start screen, and the first navigation menu.
   - Start screen: a chat-style text input. For now it only answers "hi". No real AI, no network, no provider. A stub behind the planned `LlmProvider` interface is an idea for later.
   - Menu: a floating button at the bottom right. Icon: plus (`Icons.Default.Add`, the existing `ic_add.xml` drawable). It fits an expandable menu because it signals "add or open more" and is the usual trigger for a floating action menu.
   - On tap, the button opens several smaller buttons arranged around it in a fan (radial menu), one per tool: Todo now, Shopping and Calendar later, and so on. Tapping a tool opens that tool's screen.
   - Definition of done:
     - Start screen shows a text field and a send button; sending "hi" shows the reply "hi".
     - Bottom-right button opens and closes the fan menu; each tool button navigates to its screen.
     - Todo is reachable from the menu; the other tools are added in their own phases.
     - Shared Compose UI in `commonMain`, with a unit test for the reply logic.
     - Wiring is manual (ADR 0012), no Koin yet.
   - Principles: the start screen will call the same use cases as the UI later (ADR 0005). AI stays optional and off by default (ADR 0006). The stub makes no network calls and no data leaves the device.
3. **Shopping list, basic (done, branch `feature/shopping-lists`).** Same style as todo, own tables (ADR 0013). Several lists, items with amount and unit, "Shopping done" clears the list into the trash (asks first if items are unchecked). Idea: `docs/ideas/shopping-list.md`. Added to the menu from phase 2.
4. **Calendar (next).** Added to the menu from phase 2.
5. **AI shell.** Replaces the start screen stub with the real optional chat that uses the same use cases as the UI (ADR 0005, 0006). Off by default.
6. **Later shopping extensions.**
   - Meal planner link: list fills from planned meals.
   - Shops and locations: one list per shop, exact location.
   - Prices: manual first, optional fetch later (privacy concerns in the idea doc).
7. **Workout import.**
8. **Cookbook.**
9. **Food tracker.**

Not scheduled: sync (file-based first, ADR 0008), encryption (postponed, ADR 0007), audit log (open question in the state doc).
