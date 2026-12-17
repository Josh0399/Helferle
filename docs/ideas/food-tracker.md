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

## 9c (idea from Josh, 2026-12-17, not started)
Generic foods ("Haferflocken", "Apfel") are not on a package. Plan: BLS as the offline base, OFF as the online
search for products.
- **BLS 4.0** (Bundeslebensmittelschlüssel, Max Rubner-Institut, https://www.blsdb.de): open data under CC BY 4.0
  since 2025-12-16. The citation has to be shown in the app: "Max Rubner-Institut (2025): Bundeslebensmittelschlüssel
  (BLS), Version 4.0 - Deutsche Nährstoffdatenbank. Karlsruhe. DOI 10.25826/Data20251217-134202-0".
- Checked on 2026-12-17: 7,140 foods and dishes, German and English names, values per 100 g edible part. One
  `.xlsx` (14 MB, 418 columns, 138 nutrients). Needed columns: `ENERCC` kcal, `PROT625` protein, `FAT`, `CHO` available
  carbohydrates. Codes starting with a letter group (`C` cereals, `W` sausage, `X` dishes, ...).
- Idea: a build step (or one-off script) cuts the file down to code, German name, kcal, protein, carbs, fat (about
  0.4 MB as CSV) and ships it as an app resource. Searching it is plain Kotlin in memory, like the stats. Picking a
  food copies it into the own foods (with the BLS code), so entries keep their own values (ADR 0034).
- Open questions: how raw and cooked variants and the 'X' dishes are shown in the results; whether the file is kept
  in the repo (about 0.4 MB, with the license note) or created from the download; German only or both names.
- **OFF name search** (online, opt-in with the same switch): limited to 10 searches a minute and IP, so one search
  per tap of a button, not per typed letter.
