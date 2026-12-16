# 0032 Cookbook: recipes with ingredient rows

Status: accepted
Date: 2026-12-16

## Context
Recipes from the chat were saved as todos with everything in the notes. A cookbook has to scale a recipe to other
portions, put it on a shopping list and add it to a meal plan.

## Decision
- Two tables, `recipe` and `recipe_ingredient` (schema v15). An ingredient is a row (name, optional amount, unit), not
  free text, because scaling and the shopping list need the numbers.
- Recipe units are their own enum: the shopping units plus EL, TL and Prise.
- Steps are one text column, one step per line. Nothing refers to a single step.
- Calories, protein, carbs and fat are optional and per portion, so they do not change when portions change.
- Scaling is display only (`scaledAmount`). The stored amounts always belong to the stored portions.
- An edit replaces the ingredient list: old rows are soft deleted, new rows inserted, in one transaction.

## Consequences
- Every edit leaves ingredient tombstones until the recipe is deleted forever. Acceptable at this size.
- Ingredient ids change with every edit, so nothing outside the recipe may point at an ingredient row.