# Food tracker (roadmap phase 9)

A simple version of MyFitnessPal. Replaces the weekly meal plan (8c), dropped on 2026-12-17.

## 9a
- Own food database, values per 100 g or 100 ml.
- Meals are cookbook recipes (added by Josh on 2026-12-17): they are listed as "Meals" when adding and logged by
  portion. The AI saves a meal prep as a recipe with values per portion, and logs a portion only once it is eaten.
- A day has breakfast, lunch, dinner and snacks. A day opens directly; adding is one search field and an amount.
- Daily goals: kcal plus optional protein, carbs and fat.
- Dashboard: today, last 7 days, month averages, top foods. Month calendar with kcal per day.
- AI module with its own switch.
- Nutrition labels can be photographed to fill in kcal and macros (added by Josh on 2026-12-17, ADR 0035).
- Design: ADR 0034.

## 9b (built on `feature/food-barcode`, ADR 0036)
- Scan a barcode on the device (ML Kit) and look the product up in Open Food Facts (free). The result is saved
  into the own food database, so it works offline afterwards.
- The lookup sends the barcode off the device: own switch, off by default.
- Checked on 2026-12-17: OFF asks for a User-Agent (left generic, no contact data), 15 product lookups a minute,
  ODbL (attribution); ML Kit barcode, bundled model, has no telemetry backend in the merged manifest.

## 9c (built on `feature/food-bls`, ADR 0037)
BLS 4.0 (Max Rubner-Institut, CC BY 4.0) is the offline base of generic foods, in the Add sheet as "Basic foods".
Data and search are described in ADR 0037; `tools/bls-to-csv.ps1` makes `bls.csv`.

## Ideas after 9c (not started)
- **Open Food Facts name search** (online, opt-in with the same switch as the barcode lookup): limited to 10 searches
  a minute and IP, so one search per tap of a button, not per typed letter. Products are noisy and crowd-sourced.
- English names from the BLS as a second search column.
- Ranking raw foods first, or hiding the `X` dishes, if the results are too noisy.
- Trace values (`TR`) as 0 instead of unknown, if empty macros bother in practice.

## Idea: connect prices, shopping and foods (2026-12-17, not started)
Today they are separate: `shopping_item` -> `product` -> `price` (ADR 0024) finds products with a word matcher, while
`food` has no price and no link to a product. Idea from Josh: "a carrot is a carrot".
- **Step 1, soft link (no schema change):** the existing word matcher finds the price of a food by its name or group.
  Shows "about 0.40 EUR per 100 g" on a food, a cost per diary entry and day, and kcal next to shopping items.
  Read-only. Fuzzy ("Milch" has many products).
- **Step 2, explicit link:** one nullable column (`food.product_id` or a group name), set once by the user. Exact and
  survives renames. Needs a migration. Only if step 1 proves useful.
- **Not recommended now:** one shared "thing" table for shopping, food, recipe and price. A refactor of four modules,
  against "structure only when a second use forces it".
- **Gives:** cost per meal and day, cheapest protein per euro, kcal and protein on the shopping list, recipe cost.
- **Hard part:** raw vs cooked. A shop sells "Karotten 1 kg"; BLS has "Moehren roh" and "Moehren gekocht" with different
  values. Pack sizes in g or ml already convert, so a price per 100 g is possible.