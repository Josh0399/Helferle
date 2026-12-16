# 0031 Limits and effort of the AI chat for bigger jobs

Status: accepted
Date: 2026-12-16

## Context
"A shopping list for 50 € and 14 meals, each as a recipe todo" ended in "Empty answer" or half done. Three causes,
reproduced against the real API: the 4096 output tokens (shared by thinking, tool calls and text) ran out inside the
tool call; after the last tool round the model was never asked for words; and every todo counted as one change, so
the limit of 5 changes stopped after 4 recipes.

## Decision
- Output limit 16k tokens, timeout 180 s. A cut-off without text is its own failure with its own message.
- When the tool rounds are used up, the calls are answered with "not run" and the model gets one last request to
  report. Default rounds 8 (was 4).
- `todo_add_many` adds up to 30 todos as one change with one Undo, like `shopping_add_items`. The limit of changes
  per message stays at 5.
- The chat runs at effort `medium`, set per request. Receipt jobs stay at `low`.

## Measured
The prompt above on the same data, Haiku 5.5: effort low finished 2 of 3 runs completely (about 40 s, 0.9 cents),
effort medium 3 of 3 (about 50 s, 1.2 cents). Sonnet 5.5 at low finished 2 of 2 for about 16 cents. Small samples,
but enough to stay on Haiku.
