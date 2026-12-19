# 0039 Meal builder and meal templates

Status: accepted
Date: 2026-12-19

## Context
A meal is several products (oats, milk, fruit). Until now the Add sheet logged one product and closed, so a meal
meant opening it again and again, and there was no way to reuse a combination.

## Decision
- **Meal draft in the Add sheet.** After choosing an amount, "Add and pick more" puts the product into a draft and
  returns to the search. The draft card on top of the search lists the products with a live total and has "Log N
  products" (one call, all or nothing), "Save as meal" and "Discard". While a draft exists, "Add" in the amount step
  reads "Add to meal". The plain "Add" still logs one product at once, so the fast path did not get slower.
- The draft lives in `FoodViewModel` (it survives a rotation) and is cleared when the sheet closes. Swiping the sheet
  away discards an unlogged draft.
- **Selection in the day list.** A long press selects entries, a tap then toggles. A bar at the bottom shows the live
  kcal and macros of the selection and offers "Save as meal".
- **Meal templates, not combined foods.** A template is a named list of products (`meal_template`,
  `meal_template_item`, schema v18, `17.sqm`). Each item keeps its amount and values as they were when it was saved,
  like a logged entry (ADR 0034), so a template survives a changed or deleted food. A template is not a food: it has
  no per-100 values and does not appear in the food library.
- Picking a saved meal in the Add sheet shows its products with editable amounts (values scale in proportion) and a
  total. "Add" logs one line per product, in one call. While a draft exists the products join the draft instead.
- Deleting a template asks for confirmation and is a soft delete (`deleted_at`). There is no screen to restore it yet;
  the use case `restoreTemplate` exists for one.
- Validation lives in the domain (`validatedTemplate`): a name of at most 80 characters, 1 to 60 products, each valid
  as a logged entry.

## Consequences
- Changing a saved meal's products is not possible yet: log it, change what is needed, save a new one.
- The AI cannot use meal templates. It can log foods and recipes as before. Giving it `food_search` results for
  templates is a small step if wanted.
- A template made of an estimated quick add keeps its `estimated` flag.
