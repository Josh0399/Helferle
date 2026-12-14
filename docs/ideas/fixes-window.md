# Bugfixes and improvements (next phase)

A small window before the workout import. Added on 2026-12-14.

## 1. Agent chat: copy text as raw text

- [ ] Text in the agent chat can be copied.
- [ ] Copying gives the raw Markdown source, not the rendered text.

**Done when:** pasting a copied message into a text editor shows the original Markdown.

## 2. Agent chat: render Markdown

- [ ] Messages are displayed as rendered Markdown (headings, lists, bold, code, tables).

**Done when:** no raw `**`, `#` or `-` syntax is visible in formatted messages.

## 3. Agent loses context too quickly

With tool calls etc., the chat history sent to the model fills up and context gets lost fast.

- [ ] Rework what is sent to the model with each request (currently ADR 0015).

**Possible approach:**

- Always keep the user messages and the agent's final answers.
- Replace old tool results with a one-line summary (e.g. "Added 3 items to the shopping list").
- Send full tool calls and results only for the current turn.
- When trimming, remove a tool call and its result together, never just one of them.
- Let the agent re-read current data with a tool instead of relying on old results.

**Done when:** after many tool calls, the agent still knows what was said earlier in the chat.

## 4. Units: switch to kg / L

- [ ] More than 1000 g is shown in kg.
- [ ] More than 1000 ml is shown in L.
- [ ] Converted values are rounded to the nearest 100 g / 100 ml.

| Stored | Shown |
|---|---|
| 800 g | 800 g |
| 1240 g | 1.2 kg |
| 1260 ml | 1.3 L |

**Note:** round only for display and keep the exact value in the database.

Added while doing it: plus and minus step by 100 for g and ml.

## 5. Todos: priority groups and drag and drop

- [ ] Todos are grouped by priority, with a small separator between the groups.
- [ ] Inside a group, todos can be reordered by dragging.
- [ ] A group can be sorted by date instead.
- [ ] The manual order is saved.
- [ ] Dragging stays inside the priority group; the priority changes only in the editor.
- [ ] One switch sorts every group by date. The manual order is kept for switching back.
- [ ] A new todo lands at the bottom of its group.
- [ ] Completed todos stay at the bottom and cannot be dragged.
- [ ] With the completed section open, completing a todo does not scroll the view along with it.

**Done when:** a moved todo is still in its new place in its group after an app restart.

Needs a schema migration.

## 5b. Shopping list: reorder by drag and drop

- [ ] Items can be reordered by dragging.
- [ ] The order is saved.
- [ ] A new item lands at the bottom.
- [ ] Checked items stay at the bottom and cannot be dragged.
- [ ] With the checked section open, checking an item does not scroll the view along with it.

**Done when:** a moved item is still in its new place after an app restart.

Needs a schema migration.

## 6. Chat input: room for longer messages

- [x] The "Ask Helferle" field grows over several lines for longer text (currently one line).
- [x] Tapping into the field puts the cursor at the end of the text.

**Done when:** a long message is fully readable while typing, and typing after a tap continues at the end.
