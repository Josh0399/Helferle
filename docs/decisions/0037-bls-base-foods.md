# 0037 BLS 4.0 as the offline base of generic foods

Status: accepted
Date: 2026-12-17

## Context
Own foods (ADR 0034) and the barcode lookup (ADR 0036) cover products. Generic foods ("Haferflocken", "Apfel") have
no barcode and nobody wants to type their values. The Bundeslebensmittelschluessel (BLS) 4.0 of the Max Rubner-Institut
has 7,140 generic foods and dishes with German names, values per 100 g of the edible part. Since December 2025 it is
open data under CC BY 4.0, so it may be shipped in the app if the source is named.

## Decision
- `tools/bls-to-csv.ps1` downloads the BLS from https://www.blsdb.de/download and keeps only code, name, kcal,
  protein, carbs and fat as `shared/src/commonMain/composeResources/files/bls.csv` (about 440 KB, 7,140 lines). The
  columns are found by their header (`ENERCC`, `PROT625`, `CHO`, `FAT`), not by position. The file is committed, so a
  build never needs the network. Run the script again when the BLS has a new version.
- Text such as `TR` (trace) or `<LOD` is not a number: that value stays empty (unknown), never 0. A food without kcal
  is dropped (none was).
- `BlsCatalog` reads the file once (`BlsResource`) and searches it in memory: every word of the query must be in the
  name, upper and lower case and umlauts do not matter, and the spaces are ignored as well, because the BLS writes
  "Hafer Flocken" and people type "Haferflocken". Names that start with the query come first, then shorter names.
- The Add sheet shows the matches as "Basic foods" below the own foods. Picking one **copies it into the own foods**
  (brand "BLS 4.0", unit g) and goes on to the amount, like a scanned product (ADR 0036): the entry keeps its values
  even if a later BLS version differs (ADR 0034), and the copy can be edited like any food. The brand also marks it as
  a copy, so a picked food is not offered a second time.
- Attribution: the result list shows "Source: Max Rubner-Institut, BLS 4.0 (CC BY 4.0)" and every copy carries the
  brand "BLS 4.0". The full citation is: Max Rubner-Institut (2025): Bundeslebensmittelschluessel (BLS), Version 4.0 -
  Deutsche Naehrstoffdatenbank. Karlsruhe. DOI 10.25826/Data20251217-134202-0.
- Nothing leaves the device and there is no switch: the catalog is part of the app (principle 1).

## Consequences
- The APK grows by about 0.4 MB.
- Names are German only. English names are in the source file and can be added as a column later.
- Raw, cooked and prepared variants and dishes ("Karottencremesuppe") are all in the results, as in the source.
  If that is too noisy in practice, filter by the first letter of the code (`X` are dishes) or rank raw foods first.
- A search is a linear scan of 7,000 short names on every typed letter. That is fast enough (a cold read of the file
  plus a search took 255 ms on the emulator); an index is only worth it if this ever shows.
- Open Food Facts name search (online) is not part of this decision: its limit is 10 searches a minute.