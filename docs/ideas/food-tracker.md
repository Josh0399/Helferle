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

## 9b (later, own PR)
- Scan a barcode on the device (ML Kit) and look the product up in Open Food Facts (free). The result is saved
  into the own food database, so it works offline afterwards.
- The lookup sends the barcode off the device: own switch, off by default.
- Check before building: Open Food Facts API terms and rate limits (no personal contact data in the User-Agent),
  and that the ML Kit barcode library uploads no diagnostics (ADR 0028).
