# Helferle project state (updated 2026-12-11)

Source: git history, docs/decisions, build files, CI and code on `master` (d3e0c6c, PR #6 merged).
Builds, tests and the Android app were run locally (emulator, API 37). iOS was not built (no Mac); only its Kotlin metadata compiles.

## 1. Status
- **master (done):** KMP + Compose template, Spotless/ktlint, GitHub Actions CI, ADR 0001-0003, package `dev.josh.helferle`. PR #4 (core database, first todo version) and PR #5 (CLAUDE.md, this doc) are merged.
- **PR #6 (merged, todo overhaul):**
  - iOS entry point fixed (`MainViewController` passes the database to `App`).
  - Todo feature overhauled: add, edit, complete, due date and time, priority, swipe to trash with undo, trash with restore, delete forever and empty trash (both confirmed), collapsible completed section.
  - First schema migration (v1 -> v2): unused `todo_list` table and `list_id` column removed.
  - Cleanup: template code and placeholder tests removed, unused imports fixed, Spotless in the version catalog, DB work on `Dispatchers.IO`.
  - ADRs 0004-0012 written.
- **Not started:** calendar, shopping, cookbook, food, workout, AI chat, sync, encryption (postponed on purpose, ADR 0007).

## 2. Repo layout (master)
- `shared/` KMP module, holds almost all code. Targets: androidTarget, iosArm64, iosSimulatorArm64 (framework `Shared`, static).
  - `commonMain/kotlin/dev/josh/helferle/App.kt`: composition root. Builds `TodoUseCases` and `TodoViewModel` by hand (ADR 0012), renders `TodoScreen`.
  - `core/database/DriverFactory.kt`: `DriverFactory`, `createDatabase()`, `DATABASE_NAME = "helferle.db"`.
  - `core/model/IdsAndTime.kt`: `IdGenerator`, `TimeProvider`, `RandomIdGenerator` (UUID), `SystemTimeProvider` (epoch ms).
  - `commonMain/sqldelight/.../feature/todo/data/Todo.sq`: table `todo` (current schema) and all todo queries.
  - `commonMain/sqldelight/migrations/1.sqm`: migration v1 -> v2 (table rebuild, drops `todo_list`). Schema version is now 2.
  - `feature/todo/domain/`: `TodoItem` (typed: `LocalDate`, `LocalTime`, `TodoPriority`, timestamps), `TodoDraft`, `TodoRepository`, `TodoUseCases.kt` (bundle class `TodoUseCases` plus ObserveTodos, ObserveTrash, AddTodo, UpdateTodo, SetTodoCompleted, SetTodoDue, DeleteTodo, RestoreTodo, DeleteTodoForever, EmptyTrash). Validation lives here.
  - `feature/todo/data/SqlDelightTodoRepository.kt`: maps rows to `TodoItem`, dates as ISO text, `Dispatchers.IO`.
  - `feature/todo/ui/`: `TodoViewModel` (androidx ViewModel, `StateFlow<TodoUiState>`), `TodoScreen` (stateful wrapper + stateless `TodoContent`), `TodoRow` (swipe to trash), `TodoEditorSheet` (date/time pickers, priority), `TrashSheet`, `DueLabel` (pure label logic).
  - `commonMain/composeResources/drawable/ic_*.xml`: Material icons as vector drawables (no icon library).
  - `androidMain/.../AndroidDriverFactory.kt`, `iosMain/.../IosDriverFactory.kt`, `iosMain/.../MainViewController.kt`.
  - Tests: `androidHostTest/.../feature/todo/TodoUseCasesTest.kt` (13 tests, in-memory SQLite), `androidHostTest/.../core/database/MigrationTest.kt` (2 tests), `commonTest/.../feature/todo/ui/DueLabelTest.kt` (5 tests).
- `androidApp/`: `MainActivity` creates the DB lazily and calls `App(database)`. minSdk 26, targetSdk 37.
- `iosApp/`: Xcode project from template. Not verified.
- `docs/decisions/`: ADR 0001-0012 accepted, 0013 proposed (see section 5).
- `docs/roadmap.md`: phases. `docs/ideas/`: feature ideas not yet scheduled.
- `.github/workflows/ci.yml`: JDK 17, runs `spotlessCheck`, `:shared:testAndroidHostTest`, `:androidApp:assembleDebug` on push to master/main and on PRs.

## 3. Environment and versions (from `gradle/libs.versions.toml`)
- Gradle wrapper 9.9.3. AGP 9.5.3, Kotlin 2.5.0, Compose Multiplatform 1.13.0, Material3 1.13.0 (androidx material3 1.5.0 underneath), SQLDelight 2.4.1, kotlinx-coroutines 1.11.0, kotlinx-datetime 0.8.0 (checked on Maven Central 2026-12-11), Spotless 8.12.0, androidx lifecycle 2.11.1. compileSdk 37 (minor 1), minSdk 26.
- KMP library plugin `com.android.kotlin.multiplatform.library` with `withHostTest`; test task `:shared:testAndroidHostTest`.
- JVM target 11 in modules; CI and README use JDK 17.
- Windows dev machine, Android Studio, emulator AVD `Medium_Phone_API_37.0`. Local path `D:\Josh\dev\helferle`.

## 4. Gotchas
- **SwipeToDismissBox:** do not use `rememberSwipeToDismissBoxState()` in a `LazyColumn` with undo. It is saveable, so a restored item gets its "dismissed" state back and is deleted again. `TodoRow` uses a plain `remember` and a stable `onDismiss` (the box re-runs `onDismiss` when the lambda instance changes).
- **Material3 1.5 deprecations:** `ListItem` takes the headline as trailing `content`; `rememberModalBottomSheetState` is replaced by `rememberBottomSheetState(initialValue = Hidden, enabledValues = ...)`.
- **Migrations:** Android 8 SQLite cannot `DROP COLUMN`; rebuild the table (ADR 0011). Every migration needs a test with data.
- **Sync vs. delete forever:** hard delete removes the tombstone. Must change before sync (ADR 0008).
- **ktlint does not report unused imports** in this setup; check them by hand or in Android Studio.
- **Android DB uses a rollback journal, not WAL.** To inspect it: `adb exec-out run-as dev.josh.helferle cat databases/helferle.db` via `cmd /c` with `>` (PowerShell 5.1 corrupts binary pipes). The emulator has no `sqlite3`.
- iOS is not in CI; iOS-only code can break unnoticed (ADR 0010).
- "Today" for due labels is computed when the todo list emits; it does not refresh at midnight while the app stays open.
- UI strings are hardcoded English; no localization yet.

## 5. Decisions (ADRs in `docs/decisions/`)
0001 KMP + Compose, Android first. 0002 Local-first, one SQLite file. 0003 Sync-ready schema. 0004 Feature packages in the shared module. 0005 UI and AI use the same use cases. 0006 AI optional and off by default (soft delete, confirmation, no AI bulk deletes). 0007 Encryption postponed. 0008 Sync file-based first. 0009 Time handling (UTC epoch ms for moments, `LocalDate`/`LocalTime` as ISO text for calendar values, kotlinx-datetime). 0010 Testing and CI. 0011 SQLDelight for persistence. 0012 Manual dependency wiring. All accepted.
0013 Shopping list tables separate from todo (proposed, see `docs/decisions/0013-shopping-list-own-tables.md`).

## 6. Open questions
- Review ADRs 0004-0012: details beyond the original topic list were filled in (see their text).
- Delete forever: keep a minimal tombstone now, or only when sync starts?
- Todo lists: dropped for now. Bring back when a real need appears.
- Audit log (CLAUDE.md principle 4) is not implemented yet. When and how?
- Theme: app uses the default Material theme. Own colors/typography, dynamic color on Android 12+?
- Koin: stays manual until wiring gets repetitive (ADR 0012).

## 7. Suggested next steps
1. Start screen and menu shell (next, see `docs/roadmap.md`): AI-style text prompt that answers "hi", and a bottom-right button that opens a fan menu of tools.
2. Shopping list, basic phase (after the menu shell, see `docs/ideas/shopping-list.md`). Decide ADR 0013 first.
3. Check iOS on a Mac when one is available.
4. Calendar module, then the AI shell.
5. Optional todo polish: localization via compose resources, app theme, ViewModel tests.
