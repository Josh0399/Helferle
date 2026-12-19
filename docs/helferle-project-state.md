# Helferle project state (updated 2026-12-17)

Source: git history, docs/decisions, build files, CI and code on `master` (PR #20 merged).
Builds, tests and the Android app were run locally (emulator, API 37). iOS was not built (no Mac); only its Kotlin metadata compiles.

## 1. Status
- **master (done):** KMP + Compose template, Spotless/ktlint, GitHub Actions CI, ADR 0001-0003, package `dev.josh.helferle`. PR #4 (core database, first todo version) and PR #5 (CLAUDE.md, this doc) are merged.
- **PR #6 (merged, todo overhaul):**
  - iOS entry point fixed (`MainViewController` passes the database to `App`).
  - Todo feature overhauled: add, edit, complete, due date and time, priority, swipe to trash with undo, trash with restore, delete forever and empty trash (both confirmed), collapsible completed section.
  - First schema migration (v1 -> v2): unused `todo_list` table and `list_id` column removed.
  - Cleanup: template code and placeholder tests removed, unused imports fixed, Spotless in the version catalog, DB work on `Dispatchers.IO`.
  - ADRs 0004-0012 written.
- **Roadmap phase 2 (merged, PR #9):** chat-style start screen (stub answers "hi"), fan menu (bottom-right plus button), hand-written navigation with system back (ADR 0014), keyboard fix (`adjustResize`).
- **Roadmap phase 3 (merged, PR #10):** several shopping lists, items with amount and unit, check off, +/- amount buttons, "Shopping done" clears the whole list (asks if items are unchecked; soft delete with undo), new list opens right away, trash for items and lists, schema v3 (migration `2.sqm`). Swipe/trash/list UI parts moved to `core/ui`. ADR 0013 accepted.
- **Roadmap phase 4a (merged, PR #12):** `LlmProvider` with `ClaudeProvider` (Ktor 3.6.2, Haiku 5.5), AI settings screen (switch and API key, off by default), history limited to 10 messages (ADR 0015). iOS code not compiled.
- **Branch `feature/chat-history` (merged, PR #13):** chats saved in the database (schema v4, migration `3.sqm`), History screen, New chat button, reopen and continue, crossed sparkle on messages from while AI was off (ADR 0017).
- **Branch `feature/delete-chats` (merged, PR #14):** swipe a chat in History to delete it, with Undo (soft delete, no trash screen). First step of phase 4b.
- **Branch `feature/agent-core` (merged, PR #15):** the AI reads and changes todos through tools (ADR 0016): contract in `core/ai`, `AgentRunner`, `feature/todo/ai`, proposal and done cards, settings for access and auto mode, schema v5 (`4.sqm`).
- **Branch `feature/agent-shopping` (merged, PR #16):** shopping memory (ADR 0018) and AI tools for shopping lists.
- **Branch `feature/backup-setting` (merged, PR #17):** cloud backup is a setting, off by default (ADR 0019), checked with `bmgr` on the emulator. The typed chat message is kept when leaving the start screen.
- **Fix window (roadmap phase 5, merged, PR #19 and #20):** kg/L display, multi-line chat input, rendered Markdown, last 10 turns to the model (ADR 0020), drag and drop for shopping items (schema v6), priority groups for todos (schema v7). Device test not reported yet.
- **Branch `feature/shops` (roadmap phase 7a, merged, PR #22):** shops with a postal code for shopping lists (schema v9, 8.sqm, ADR 0023).
- **Branch `feature/prices` (roadmap phase 7b, P1 built, device test open):** approximate prices instead of the REWE API (dropped 2026-12-15). Schema v10 and v11 (`9.sqm`: `product`, `price`, item columns `product_id` and `custom_price_cents`; `10.sqm`: `price.unit`), usual-product estimator in `feature/shopping/price/`, price line per item, `PriceSheet`, list total (ADR 0024). P2 built on `feature/receipt-import`, device test open: Lidl Plus parser, `receipt` table (schema v12, `11.sqm`), `ImportReceipt`, ML Kit OCR (`AndroidReceiptScanner`), multi-select screenshot picker (one review per receipt: save or skip) and review screen (entry: "Receipt" button on the Shopping lists screen). ADR 0025. Fix round on the same branch after Josh's first test (`fixesFound`): receipts are read in 1200 px tiles and by word (all 33 sample receipts balance, was 1 of 33), a new Lidl shop is proposed from the receipt's postal code and city, the item editor saves on dismiss, the total sits next to the shop chip, the price estimates are built once per price book and run off the main thread (366 ms to 35 ms for 150 items x 20,000 prices), a name is one product, the price sheet is "Automatic" plus "Manual…", an optional pack size per product converts piece and kg/L prices (schema v13, `12.sqm`), the AI sorts receipt lines into as printed / tidied / dropped and the user confirms (opt-in, ADR 0026), and a Products screen lists the price book by group and shop (button "Products" on the Shopping lists screen). Whole-app performance was measured on the emulator with a generated database (2,000 todos, 30 lists x 150 items, 2,000 products, 20,000 prices, 300 receipts, 200 chats): cold start 1,7 s (debug build), +/- on a 150-item list p99 19 ms, scrolling 0-4 % janky frames; the 2,000-todo list scrolls at 11 % janky frames (debug build, emulator). Next: P3 paper receipts, remembered aliases for fixed names. Design: `docs/ideas/receipt-prices.md`.
- **Branch `feature/agent-prices` (on top of `feature/receipt-batch`, merge that first, 2026-12-16):** the AI chat can read prices and estimate a list against a budget (module `prices`, own switch "Access to prices", off by default, ADR 0030). Also fixed the chat for big jobs (cut-off answers, tool rounds, several todos as one change, medium effort, ADR 0031). Tested on the emulator against the real API; Josh's device test is open.
- **Branch `feature/receipt-batch` (PR open, 2026-12-16):** several receipts can be reviewed together (one decision and one AI question per product), confirmed names, groups and drops are remembered for later imports (schema v14, `13.sqm`, table `receipt_alias`), a shop is preselected only on an exact postal-code match, and P3 has started: photos of paper receipts via the system camera plus a generic parser. ADR 0027. Checked on the emulator: all 33 Lidl screenshots still balance in one batch; of 8 web photos the 3 REWE receipts balance, Edeka and paper Lidl need fixes in review. Performance, 2,000-todo list on the emulator: debug p90 22-24 ms / p99 34 ms, release p90 18 ms / p99 19 ms (the janky-% of the release build flips between 0,6 and 17 % because frames sit on the deadline), so no fix was made. While reviewing, the receipt picture is shown as a preview (fullscreen on tap, double tap zooms) and the import can be cancelled; camera photos are kept in the cache until the import ends and never stored. An import can also be read by the AI (switch "Analyze with AI", off by default, sends the picture with the user's key, ADR 0029); covered by unit tests, not yet tried against the real API. Josh's device test is open.
- **Branch `feature/workout-import` (roadmap phase 6, merged, PR #21):** workout tables (schema v8, `7.sqm`), Strive backup import (ADR 0021), a Workout tool in the fan menu with an overview and the import, five read-only AI tools with their own consent, and modules loaded per message (ADR 0022). Import checked against the sample backup in a temporary test. Josh tested the import, the screen and the chat on a device on 2026-12-14: passed.
- **Cookbook (roadmap phase 8):** 8a merged (PR #27): recipes with list, reading view, portion stepper, editor, trash (schema v15, ADR 0032). 8b merged (PR #28, 2026-12-17): add a recipe to a shopping list with preview and undo, AI module `cookbook` behind its own switch (ADR 0033). Device test passed. 8c (meal plan) is dropped.
- **Food tracker (roadmap phase 9a, merged, PR #29, 2026-12-17):** own foods, diary (four meals), goals, dashboard, month view, "Mealtracker" opens on today, AI module `food` that can also log planned meals on future days (schema v16, ADR 0034). Nutrition label scan: system camera, ML Kit text recognition with the words straightened by the text angle, a parser for German and English labels, and an opt-in AI fallback whose values win when it is asked (ADR 0035). Checked on six real label photos on the emulator; the unit tests use the OCR rows of those photos.
- **Barcode scan (roadmap phase 9b, merged, PR #30, 2026-12-17):** a food can carry its barcode (schema v17, `16.sqm`); the barcode is read from a photo with the bundled ML Kit model; an own food with that barcode is found offline, an unknown one is looked up in Open Food Facts only with the switch "Look up barcodes online" (dashboard, off by default, setting in `AiSettings`). Only the number and a generic User-Agent are sent. ADR 0036.
- **Basic foods (roadmap phase 9c, branch `feature/food-bls`, 2026-12-17, device test open):** BLS 4.0 (7,140 generic foods, CC BY 4.0) ships as `bls.csv` (made by `tools/bls-to-csv.ps1`), is searched in memory and shown as "Basic foods" in the Add sheet; picking copies the food into the own foods (brand "BLS 4.0"). No schema change, nothing is sent. ADR 0037. Open idea: Open Food Facts name search. Merged as PR #31.
- **Notes quick wins (roadmap phase 9d, branch `feature/notes-quick-wins`, 2026-12-19, device test open):** with protein, carbs and fat all set the calorie goal is their sum (4/4/9, `Goals.validated()`, read-only field in the goals dialog), AI tool `food_set_goals` (card, undo), and an AI answer keeps loading when the app is minimized: `BackgroundWork` around `AgentRunner.run`, a `dataSync` foreground service `ChatKeepAliveService` in `androidApp` while a turn runs (before: "No connection" after leaving the app). ADR 0038. CLAUDE.md has a new section "Scripts and repeated work". Planned next, in this order: meal builder with meal templates, live camera for barcode and label (CameraX), recipe import from link (JSON-LD first, AI fallback) and photo. Workout: B/C after that, export to Strive only with a backup that contains a real plan. Ideas: `D:\Josh\dev\temp\helferle-notes.md` and `helferle-workout-addon-ideas.md`.
- **Not started:** calendar, workout browsing and editing, sync, encryption (postponed on purpose, ADR 0007).

## 2. Repo layout (master)
- `shared/` KMP module, holds almost all code. Targets: androidTarget, iosArm64, iosSimulatorArm64 (framework `Shared`, static).
  - `commonMain/kotlin/dev/josh/helferle/App.kt`: composition root and router. Builds use cases and ViewModels by hand (ADR 0012); `when (navigator.current)` picks the screen (ADR 0014).
  - `core/navigation/`: `Route` (sealed, string encode/decode), `Navigator` (saveable back stack, `NavigationBackHandler`).
  - `core/ui/`: `FanMenu`, `BackButton`, `SwipeToTrashBox`, `TrashSheet` + `ConfirmDeleteDialog`, `ListParts` (QuickAddField, TrashButton, CollapsibleHeader, EmptyState).
  - `feature/assistant/`: domain (`LlmProvider`, `AgentRunner`, `decideAction`, chat and card use cases), data (`ClaudeProvider`, `Chat.sq`), ui (start screen, cards, history).
  - `core/model/ManualOrder.kt`: `keysAfterMove`, the sort keys for drag and drop (todo and shopping).
  - `core/ui/Reorder.kt`: `DragHandle`, `DragOrder`, `Lifted`, `KeepScrollPosition`.
  - `core/ai/`: `AgentTool`, `ActionHandler`, `AgentToolbox`, `AgentModule`: what a module offers to the AI.
  - `feature/shopping/`: domain (`ShoppingList`, `ShoppingItem`, `ShoppingUnit`, `formatQuantity`/`parseQuantity`, `ShoppingUseCases`), data (`Shopping.sq`, `SqlDelightShoppingRepository`), ui (lists screen, list screen, item editor sheet, ViewModels).
  - `feature/workout/`: domain (`WorkoutRows`, `WorkoutRepository`, `WorkoutLog`: all reads in plain Kotlin, `WorkoutUseCases`), data (`Workout.sq`, `SqlDelightWorkoutRepository`), strive (reader, `mergeStrive`, `StriveImport`, `StriveFiles` with `AndroidStriveFiles` in `androidMain`), ai (`WorkoutAgentTools`), ui (`WorkoutScreen`, import block).
  - `core/database/DriverFactory.kt`: `DriverFactory`, `createDatabase()`, `DATABASE_NAME = "helferle.db"`.
  - `core/model/IdsAndTime.kt`: `IdGenerator`, `TimeProvider`, `RandomIdGenerator` (UUID), `SystemTimeProvider` (epoch ms).
  - `commonMain/sqldelight/.../feature/todo/data/Todo.sq`: table `todo` (current schema) and all todo queries.
  - `commonMain/sqldelight/migrations/1.sqm`: v1 -> v2 (table rebuild, drops `todo_list`). `2.sqm`: v2 -> v3 (shopping tables). `3.sqm`: v3 -> v4 (`chat`, `chat_message`). `4.sqm`: v4 -> v5 (card columns). `5.sqm`: v5 -> v6 (`shopping_item.sort_key`). `6.sqm`: v6 -> v7 (`todo.sort_key`). `7.sqm`: v7 -> v8 (workout tables). Schema version is now 17 (14.sqm: v14 -> v15, cookbook; 15.sqm: v15 -> v16, food tracker; 16.sqm: v16 -> v17, food.barcode). 13.sqm: v13 -> v14 (receipt_alias). 8.sqm: v8 -> v9 (shop, shopping_list.shop_id). 9.sqm: v9 -> v10 (product, price, item price columns). 10.sqm: v10 -> v11 (price.unit). 11.sqm: v11 -> v12 (receipt, price.receipt_id). 12.sqm: v12 -> v13 (product.pack_amount, product.pack_unit).
  - `feature/todo/domain/`: `TodoItem` (typed: `LocalDate`, `LocalTime`, `TodoPriority`, timestamps), `TodoDraft`, `TodoRepository`, `TodoUseCases.kt` (bundle class `TodoUseCases` plus ObserveTodos, ObserveTrash, AddTodo, UpdateTodo, SetTodoCompleted, SetTodoDue, DeleteTodo, RestoreTodo, DeleteTodoForever, EmptyTrash). Validation lives here.
  - `feature/todo/data/SqlDelightTodoRepository.kt`: maps rows to `TodoItem`, dates as ISO text, `Dispatchers.IO`.
  - `feature/todo/ui/`: `TodoViewModel` (androidx ViewModel, `StateFlow<TodoUiState>`), `TodoScreen` (stateful wrapper + stateless `TodoContent`), `TodoRow`, `TodoEditorSheet` (date/time pickers, priority), `DueLabel` (pure label logic).
  - `commonMain/composeResources/drawable/ic_*.xml`: Material icons as vector drawables (no icon library).
  - `androidMain/.../AndroidDriverFactory.kt`, `iosMain/.../IosDriverFactory.kt`, `iosMain/.../MainViewController.kt`.
  - Tests (83 in total, partly listed here): `TodoUseCasesTest` (13), `ShoppingUseCasesTest` (16), `MigrationTest` (3) in `androidHostTest` (in-memory SQLite); `DueLabelTest` (5), `QuantityTest` (5), `NavigatorTest` (5), `FanMenuTest` (2) in `commonTest`.
- `androidApp/`: `MainActivity` creates the DB lazily and calls `App(database)`. Manifest uses `windowSoftInputMode=adjustResize`. minSdk 26, targetSdk 37.
- `iosApp/`: Xcode project from template. Not verified.
- `docs/decisions/`: ADR 0001-0038 accepted (see section 5).
- `docs/roadmap.md`: phases (shopping extensions are next). `docs/ideas/`: feature ideas not yet scheduled (`agent-layer.md` is the AI brainstorm).
- `.github/workflows/ci.yml`: JDK 17, runs `spotlessCheck`, `:shared:testAndroidHostTest`, `:androidApp:assembleDebug` on push to master/main and on PRs.

## 3. Environment and versions (from `gradle/libs.versions.toml`)
- Gradle wrapper 9.9.3. AGP 9.5.3, Kotlin 2.5.0, Compose Multiplatform 1.13.0, Material3 1.13.0 (androidx material3 1.5.0 underneath), SQLDelight 2.4.1, kotlinx-coroutines 1.11.0, kotlinx-datetime 0.8.0 (checked on Maven Central 2026-12-11), navigationevent-compose 1.1.0 (`org.jetbrains.androidx.navigationevent`, the version Compose UI 1.13.0 depends on), Spotless 8.12.0, androidx lifecycle 2.11.1, multiplatform-markdown-renderer-m3 0.46.0, reorderable (`sh.calvin.reorderable`) 3.1.0. compileSdk 37 (minor 1), minSdk 26.
- KMP library plugin `com.android.kotlin.multiplatform.library` with `withHostTest`; test task `:shared:testAndroidHostTest`.
- JVM target 11 in modules; CI and README use JDK 17.
- Windows dev machine, Android Studio, emulator AVD `Medium_Phone_API_37.0`. Local path `D:\Josh\dev\helferle`.

## 4. Gotchas
- **SwipeToDismissBox:** do not use `rememberSwipeToDismissBoxState()` in a `LazyColumn` with undo. It is saveable, so a restored item gets its "dismissed" state back and is deleted again. `TodoRow` uses a plain `remember` and a stable `onDismiss` (the box re-runs `onDismiss` when the lambda instance changes).
- **Material3 1.5 deprecations:** `ListItem` takes the headline as trailing `content`; `rememberModalBottomSheetState` is replaced by `rememberBottomSheetState(initialValue = Hidden, enabledValues = ...)`.
- **ML Kit upgrades:** the manifest removes datatransport's `cct` backend so nothing is uploaded (ADR 0028). After an upgrade, check that the merged manifest has no `backend:` entry.
- **Migrations:** Android 8 SQLite cannot `DROP COLUMN`; rebuild the table (ADR 0011). Every migration needs a test with data.
- **Sync vs. delete forever:** hard delete removes the tombstone. Must change before sync (ADR 0008).
- **ktlint does not report unused imports** in this setup; check them by hand or in Android Studio.
- **Android DB uses a rollback journal, not WAL.** To inspect it: `adb exec-out run-as dev.josh.helferle cat databases/helferle.db` via `cmd /c` with `>` (PowerShell 5.1 corrupts binary pipes). The emulator has no `sqlite3`.
- **Back button:** `BackHandler` from `ui-backhandler` is deprecated in Compose 1.13; use `NavigationBackHandler` + `rememberNavigationEventState(NavigationEventInfo.None)`.
- **Keyboard:** without `adjustResize` in the manifest, Android pans the window and `imePadding()` adds the keyboard height a second time.
- **Commit messages from PowerShell 5.1:** `Set-Content -Encoding utf8` writes a BOM into `git commit -F` files. Use `git commit -m` or `[IO.File]::WriteAllText`.
- **Device test data:** the emulator database holds test data from 2026-12-15 (3 imported Lidl receipts, 2 Lidl shops, a list "Wocheneinkauf"). Two receipts were saved before the date fix and carry today's date.
- **Emulator started with `-no-snapshot-save`** throws away data changes on exit; test todos/lists vanish next boot.
- iOS is not in CI; iOS-only code can break unnoticed (ADR 0010).
- "Today" for due labels is computed when the todo list emits; it does not refresh at midnight while the app stays open.
- UI strings are hardcoded English; no localization yet.
- **LazyColumn follows the first visible row** when it moves. `KeepScrollPosition` prevents this on check off.
- **Markdown in the chat** is parsed with `immediate = true`; parsed in the background, the empty first frame breaks the auto scroll.
- Todos sort by date by default, so drag handles only show after turning off the "By date" chip.

## 5. Decisions (ADRs in `docs/decisions/`)
0001 KMP + Compose, Android first. 0002 Local-first, one SQLite file. 0003 Sync-ready schema. 0004 Feature packages in the shared module. 0005 UI and AI use the same use cases. 0006 AI optional and off by default (soft delete and confirmation; auto mode deletes without asking, no AI hard deletes). 0007 Encryption postponed. 0008 Sync file-based first. 0009 Time handling (UTC epoch ms for moments, `LocalDate`/`LocalTime` as ISO text for calendar values, kotlinx-datetime). 0010 Testing and CI. 0011 SQLDelight for persistence. 0012 Manual dependency wiring. 0013 Shopping list uses its own tables. 0014 Hand-written navigation. All accepted. 0015 AI provider and API key on device: accepted. 0016 agent tools, bounded loop and confirmation cards: accepted. 0017 chat history stored on the device: accepted. 0018 the shopping trash is the memory: accepted. 0019 cloud backup is opt-in: accepted. 0020 the AI history is cut by turns: accepted. 0021 own workout tables, Strive wins on re-import: accepted. 0022 AI modules are loaded per message: accepted. 0023 shops own table, postal code only: accepted. 0024 approximate prices from receipts, 0025 receipt import: accepted. 0026 the AI sorts receipt lines, the user confirms; pack size per product: accepted. 0027 batch review and remembered receipt aliases: accepted. 0028 ML Kit diagnostics upload switched off: accepted. 0029 to 0033 receipt AI, prices module, chat for big jobs, cookbook and its AI module: accepted. 0034 food tracker, 0035 nutrition label scan, 0036 barcode scan, 0037 BLS base foods, 0038 AI answer in the background and calories from macros: accepted.

## 6. Open questions
- Review ADRs 0004-0012: details beyond the original topic list were filled in (see their text).
- Delete forever: keep a minimal tombstone now, or only when sync starts?
- Todo lists: dropped for now. Bring back when a real need appears.
- Audit log (CLAUDE.md principle 4) is not implemented yet. Decided: later, before sync.
- Tool limit: solved by ADR 0022. 14 strict tools (todo, shopping); a new module that writes has to watch the limit of 20. Cost budget and repeat stop: `docs/ideas/tool-selection.md`.
- Theme: app uses the default Material theme. Own colors/typography, dynamic color on Android 12+?
- Koin: stays manual until wiring gets repetitive (ADR 0012). `App.kt` now wires three features; revisit with calendar.
- Red root `build.gradle.kts` in Android Studio: Gradle builds fine; need the hover text to find the cause.


## 7. Suggested next steps
1. Later shopping extensions (`docs/roadmap.md`, phase 7). Possible cost step: prompt caching.
2. Check iOS on a Mac when one is available.
3. Optional todo polish: localization via compose resources, app theme, ViewModel tests.
