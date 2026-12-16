# 0030 The AI chat can read prices, behind its own switch

Status: accepted
Date: 2026-12-16

## Context
The price book (ADR 0024) knows what the user pays for things. With it the chat can answer "what does my list cost"
or make a shopping list for 40 €. Purchase history (what, when, at which shop) is more than the user agreed to send
when they allowed access to todos and shopping lists.

## Decision
- A new agent module `prices` with two read-only tools: `prices_products` (bought products with their last price) and
  `prices_estimate` (what items or a list would cost, compared with a budget).
- It has its own switch "Access to prices", off by default, only usable while access to shopping lists is on, and
  switched off with it.
- Sums and the budget comparison are computed in the app with `estimatePrice`, the estimator of the list screen. The
  model chooses items, it never adds up prices.
- There are no price-writing tools. A list made for a budget is created with `shopping_add_items`, so confirmation
  cards and undo apply as usual.

## Consequences
- Items without a price history are reported as unknown, so a total can be lower than the real bill.
- With the switch on, product names, prices, dates and shop names (with postal code) go to Anthropic when the model
  opens the module.
