# Idea: agent layer (AI assistant across modules)

Status: **idea, not decided.** Proposals from the brainstorm of 2026-12-12.
Decisions that follow from this are written as proposed ADRs (0015, 0016).
Principles: AI off by default (ADR 0006), AI uses the same use cases as the UI (ADR 0005), no secrets in the repo, no encryption work (ADR 0007).

## Goals
- Keep AI cost as low as possible.
- Multi-step workflows across modules. Example: "I don't feel well" → check the week (food, training, calendar) → suggest changes → meal plan, recipes, shopping list, cost estimate.
- Own price fetcher (enter a postal code, get prices). Start with REWE and Lidl. See "Price fetcher" below.

## Architecture (proposal)
- One short **skill text** per module (when to use it, rules, examples) plus **typed tools**.
- The agent never touches the database directly:
  `LLM → Kotlin tool → use case → repository → DB (+ sync change file later)`.
- Kotlin calculates, the LLM judges, the user approves.

Functions per module (names are placeholders):
- `getSummary(range)`: short facts for the LLM (counts, next items, not raw rows).
- `search(filter)`: matching entries only.
- `createDraft(data)`: proposed change, not saved yet.
- `commit(draftId)`: saves. Only callable by the confirm button in the UI, never by the model alone.

## Multi-step workflow (fixed, not free-running)
1. Check in with one short question (LLM).
2. Collect the week's data (Kotlin).
3. Suggest 2–3 options (LLM), user picks one.
4. Draft meal plan and recipes (LLM).
5. Build shopping list and cost estimate (Kotlin).
6. Preview, confirm, save (user, then Kotlin).

Roughly 2–3 model calls per run. Fixed steps keep cost and behaviour predictable.

## Keeping it cheap (to verify with real numbers)
- Fixed workflows instead of a free-running agent.
- Load a module's skill text only when needed. Use a small model by default.
- Compact tool results and a short chat history. Prompt caching where the provider supports it (check provider docs before relying on it).
- Simple quick adds (e.g. "milk 2") parsed locally without the model.

## Safety and privacy
- Soft delete, enforced in code; auto mode deletes without asking (ADR 0006). No AI hard deletes.
- Health topics: suggest habits, no diagnoses. Persistent or serious complaints → see a doctor.
- Send summaries to the cloud model, not raw entries. Show the user what is sent before the first request.
- API key is stored on the device only, never in the repo (see proposed ADR 0015).

## Price fetcher (idea, unverified)
- One `PriceSource` interface. Store shop, market (postal code or store), date and source with every price.
- Sources, in order:
  1. Own prices: entered by hand, later from receipts (e.g. REWE eBon, Lidl Plus). To verify what export formats exist.
  2. [Open Prices](https://prices.openfoodfacts.org/): free, community data, patchy coverage (unverified for German shops).
  3. Optional private experiment: [unofficial REWE client](https://github.com/ByteSizedMarius/rewerse-engineering).
     **Legal risk:** it needs certificates taken from the official app, can break at any time, and likely breaks REWE's terms of use. Not legal advice. Do not ship it in a release. Keep it out of the default build.
- Lidl: no public API known. Expect mostly weekly offers for groceries (unverified).
- Ingredient → product matching: the LLM suggests once, the user confirms, Kotlin reuses the link.
- Show unknowns in the result, e.g. "about 23 €, 3 items unknown".

## Open questions
- Which provider first, and how the user gets and enters an API key (proposed ADR 0015).
- Which model sizes and prices apply. Not verified yet; check the provider's pricing page before deciding.
- Does the test account need a paid API plan? Check the provider's current billing rules; not verified.
- Where the first skill text lives (code resource or doc).
- When the audit log (CLAUDE.md principle 4) comes in. The AI needs it before it can commit changes.
