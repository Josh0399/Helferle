# 0033 Recipes on the shopping list, and AI access to the cookbook

Status: accepted
Date: 2026-12-16

## Context
A recipe should go on a shopping list in one step, without duplicating what is already there. Recipe units and
amounts do not always fit the list: spoons cannot be bought, and pieces cannot be added to grams.

## Decision
- A pure planner (`planAdditions`) decides per ingredient: new item, raise the amount (converting g/kg and ml/L into
  the unit on the list), already there, or check the amount. It never guesses between units that do not convert.
- Spoons, pinches and "to taste" become 1 pcs if the item is missing and change nothing if it is on the list.
- `AddToShoppingList` applies the plan through the existing `AddShoppingItem`. The preview, the button and the AI share
  it. One undo replays the single undos in reverse order.
- The AI gets a `cookbook` module behind its own switch, which only counts together with the todo and shopping access.
- While the cookbook is allowed, the todo instructions no longer tell the model to save recipes as todos. Module
  instructions are therefore read per message.
- Records of past AI changes are left out of the chat history while the module that made them is switched off.

## Consequences
- Nothing remembers which recipe put an item on a list. Adding the same recipe twice doubles the amounts.
- Names match like everywhere on a list (case and spacing only): "Tomate" and "Tomaten" are two items.