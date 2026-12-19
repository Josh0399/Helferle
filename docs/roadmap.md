# Roadmap

Order of phases. Each phase is one small, shippable step. Sizes are not estimated yet.

1. **Todo (done).** Add, edit, complete, due date and time, priority, trash with restore. Merged in PR #6.
2. **Start screen and menu shell (done).** Chat-style start screen (stub, no AI yet) and the fan menu (bottom right). ADR 0014.
3. **Shopping list, basic (done).** Own tables (ADR 0013). Idea: `docs/ideas/shopping-list.md`.
4. **AI interface (done).** Connect Claude first, then the chat. Off by default (ADR 0006). Idea and open questions: `docs/ideas/agent-layer.md`.
   - 4a (done). Connect Claude: `LlmProvider` interface, API key entered in settings and stored on the device only (ADR 0015). Test with a separate test account. No key in the repo.
   - 4b (done). The chat works with the modules (ADR 0016). Tools call the same use cases as the UI (ADR 0005). Todo first, then shopping. The user confirms every change, or turns on auto mode.
   - Definition of done (4b): AI off by default; user can switch it on and see what is sent; a todo or shopping change proposed by the AI is saved only after the user confirms, unless auto mode is on; no AI hard deletes; unit tests for tool calls with a fake provider.
5. **Bugfixes and improvements (done).** Small window before the next feature: render Markdown in the
   chat, copy messages as raw text, send better history to the AI, show large amounts in kg and L,
   todos grouped by priority, drag and drop reordering for todos and shopping items, a chat input
   that fits longer messages.
   Details: `docs/ideas/fixes-window.md`.
6. **Workouts (done).** Import of a Strive backup (ADR 0021), a Workout tool
   with an overview, and read access for the AI (ADR 0022). Idea: `docs/ideas/workout-import.md`.
   Browsing, editing, routines and plans were dropped from this phase on 2026-12-14.
7. **Later shopping extensions.**
   - 7a (done, PR #22). Shops: a list can belong to a shop (name, chain, postal code only, no address or map). ADR 0023.
   - 7b. Approximate prices learned from receipts (changed on 2026-12-15, the REWE API idea is dropped).
     Nothing leaves the device. Idea and design: `docs/ideas/receipt-prices.md`.
     - P1. Price model: products with a group ("Milch"), prices per shop, the usual product as the estimate,
       the user can pick another product or type a price, a list total. Manual prices first.
     - P2 (built, device test open). Import Lidl Plus receipts (screenshots, on-device OCR) with a review screen. ADR 0025.
     - P3 (started, ADR 0027). Photo of a paper receipt, a generic parser next to the Lidl one.
   - Meal planner link: dropped with 8c.
8. **Cookbook.** In three steps (planned 2026-12-16):
   - 8a (done). Recipes with ingredients, steps, nutrition per portion and portion scaling. ADR 0032.
   - 8b (done, PR #28). Put a recipe on a shopping list (amounts add up), and AI tools for the cookbook with their own switch. ADR 0033.
   - 8c. Meal plan for the week: dropped on 2026-12-17 in favour of the food tracker (phase 9).
9. **Food tracker.** Idea: `docs/ideas/food-tracker.md`.
   - 9a (done, PR #29). Own foods, diary with four meals, goals, dashboard, month view, AI module, nutrition label scan. ADR 0034, 0035.
   - 9b (done, PR #30). Barcode scan and Open Food Facts lookup. ADR 0036.
   - 9c (built, device test open). BLS 4.0 (CC BY 4.0) as the offline base of generic foods in the Add sheet search. ADR 0037. Open Food Facts name search is still an idea: `docs/ideas/food-tracker.md`.
   - 9d (branch `feature/notes-quick-wins`, device test open). Calories follow from macros, AI tool to set goals, the AI answer keeps loading when the app is minimized. ADR 0038. Next, from Josh's notes of 2026-12-19: meal builder with templates, live camera (barcode and label), recipe import from link and photo.
   - 9e (branch `feature/meal-builder`, device test open). Meal draft in the Add sheet, selection total in the day list, meal templates. ADR 0039.
   - 9f (branch `feature/live-camera`, device test open). A live camera in the app: barcode is used the moment it is seen, label with a shutter. CameraX. ADR 0040.
   - 9g (branch `feature/recipe-import`, device test open). Recipe import in the cookbook: from a link (page recipe data read on the phone, AI only as a fallback), from a photo (Claude, opt-in), and "Share to Helferle" from the browser. The result opens the editor, nothing is saved by the import. ADR 0041.
   - 9h (on the same branch). Add sheet redesign: the label camera is a window in the form with the icon next to kcal, the barcode button sits next to the title, New food and Quick add float. ADR 0042.
10. **Calendar.** Moved to the end on 2026-12-13.

Not scheduled: sync (file-based first, ADR 0008), encryption (postponed, ADR 0007), audit log (open question in the state doc).
