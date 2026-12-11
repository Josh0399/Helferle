# Helferle project state (rebuilt 2026-12-11 from repo josh0399/helferle)

Source: git history, docs/decisions, build files, CI, code on `master` and `origin/feature/core-database`. Nothing was compiled or run. Items marked (inferred) come from reading code only.

## 1. Status
- **master (done):** KMP + Compose template, Spotless/ktlint, GitHub Actions CI, ADR 0001-0003. README says "Phase 0 done". Package renamed to `dev.josh.helferle` (PR #3).
- **feature/core-database (open PR #4, not merged):** first real feature. SQLDelight setup, Todo data layer, use cases, presenter, Compose screen, unit tests. Latest PR CI run: success (Android checks only).
- **In progress:** Todo basics on the feature branch. Add, complete, soft delete, due date, and the repo-level trash query are in. Edit and trash UI are not.
- **Not started:** calendar, shopping, cookbook, food, workout, AI chat, sync, encryption (postponed on purpose).

## 2. Repo layout (branch feature/core-database)
- `shared/` KMP module, holds almost all code. Targets: androidTarget, iosArm64, iosSimulatorArm64 (framework `Shared`, static).
  - `commonMain/kotlin/dev/josh/helferle/App.kt`: `App(database: HelferleDatabase)`, wires Todo presenter and renders `TodoScreen`. Manual wiring, no DI.
  - `core/database/DriverFactory.kt`: `DriverFactory` fun interface, `createDatabase()`, `DATABASE_NAME = "helferle.db"`.
  - `core/model/IdsAndTime.kt`: `IdGenerator`, `TimeProvider` (fun interfaces), `RandomIdGenerator` (UUID), `SystemTimeProvider` (epoch ms).
  - `commonMain/sqldelight/dev/josh/helferle/feature/todo/data/Todo.sq`: tables `todo_list` (unused so far) and `todo`; queries: selectActiveTodos, selectDeletedTodos, insertTodo, updateTodo (no repo method yet), setCompleted, softDeleteTodo, restoreTodo, setDue.
  - `feature/todo/domain/`: `TodoItem` (data class, no timestamps), `TodoRepository` (interface), `TodoUseCases.kt` (ObserveTodos, AddTodo, SetTodoCompleted, DeleteTodo, RestoreTodo, SetTodoDue).
  - `feature/todo/data/SqlDelightTodoRepository.kt`: implements repo on SQLDelight, `Dispatchers.Default`.
  - `feature/todo/ui/TodoPresenter.kt`: StateFlow of todos, add/setCompleted/delete. No due date or edit or trash in presenter.
  - `feature/todo/ui/TodoScreen.kt`: heading "My Todos", input + Add, list with checkbox, due text. About 190 lines.
  - `androidMain/.../AndroidDriverFactory.kt`, `iosMain/.../IosDriverFactory.kt` (NativeSqliteDriver), `iosMain/.../MainViewController.kt`.
  - Tests: `androidHostTest/.../feature/todo/TodoUseCasesTest.kt` (7 tests, in-memory JDBC SQLite, covers add, blank reject, sort, trash+restore, due set/clear, due time without date rejected, due sort). Template placeholders still present: `SharedLogicAndroidHostTest`, `SharedCommonTest`, `SharedLogicIOSTest` (assert 1+2==3).
- `androidApp/`: `MainActivity` creates DB lazily with `AndroidDriverFactory(applicationContext)`, calls `App(database)`. minSdk 26, targetSdk 37, versionCode 1.
- `iosApp/`: Xcode project from template (ContentView, iOSApp.swift, Config.xcconfig). Not verified.
- `docs/decisions/0001-0003`: see section 5.
- `.github/workflows/ci.yml`: JDK 17 Temurin, runs `spotlessCheck`, `:shared:testAndroidHostTest`, `:androidApp:assembleDebug`. Triggers: push to master/main, and PRs.

## 3. Environment and versions (from build files)
- Gradle wrapper 9.9.3. Root plugins include Spotless 8.12.0 (ktlint).
- Versions in `gradle/libs.versions.toml`: AGP 9.3.1 on master, 9.5.3 on branch; Kotlin 2.5.0; Compose Multiplatform 1.13.0; Material3 1.13.0; compileSdk 37 (minor 1); minSdk 26; SQLDelight 2.4.1 (branch); kotlinx-coroutines 1.11.0 (branch). Not verified against Maven. Check before changing.
- Uses KMP library plugin `com.android.kotlin.multiplatform.library`, and `withHostTest`. Test task name is `:shared:testAndroidHostTest`.
- `gradle.properties`: configuration cache and build cache on.
- JVM target 11 in modules; CI runs JDK 17. README says JDK 17.
- Windows dev machine (Josh). `gradlew.bat` present. Local path `D:\Josh\dev\helferle`.

## 4. Gotchas (inferred unless noted)
- **iOS entry point is likely broken on the branch:** `MainViewController.kt` still calls `App()` with no argument, but `App` now needs a `HelferleDatabase`. Android CI will not catch this. Fix before iOS work.
- Branch removed the `@Preview` in MainActivity. Fine, but `App` has no preview now.
- `mapTodo` ignores `deletedAt` and `listId`. Fine for now, but a trash item and a live item map to the same `TodoItem`.
- `TodoItem` has no `createdAt`/`updatedAt`/`deletedAt`. The ADR 0003 sync rules are only partly in code (IDs, timestamps in SQL, not in domain model).
- `SetTodoDue` rejects a due time without a date. Good, and tested.
- `dueDatesSortBeforeTodosWithoutDueDate` test relies on string sort of `YYYY-MM-DD`. OK for that format.
- `todo_list` table exists with no code. Lists are not a feature yet. Consider removing until needed (YAGNI).
- Template placeholder tests (`1+2==3`) still in place. Harmless, can be deleted.
- ADR says SQLDelight 2.3.2, branch uses 2.4.1. Update the ADR or the toml.

## 5. Decisions (ADRs)
- Written in `docs/decisions/`: 0001 KMP + Compose, Android first (accepted). 0002 Local-first, one SQLite file (accepted). 0003 Sync-ready schema: UUID ids, created/updated/deleted_at, UTC epoch ms, soft delete (accepted).
- Missing (listed in project memory, not in repo): 0004 feature packages in shared module, 0005 UI and AI use same use cases, 0006 AI optional, 0007 encryption postponed, 0008 sync file-based first, 0009 time handling, 0010 testing and CI.
- Decided in code but without ADR: SQLDelight for persistence, manual DI (no Koin yet), features in `shared`, `Dispatchers.Default` in repo, `TodoPresenter` gets a `CoroutineScope`.

## 6. Open questions
- Merge PR #4 to master when iOS entry point is fixed or accepted as known issue?
- Trash UI: separate screen or a filter on the list?
- Edit flow: add `updateTodo` repo method and use case, or wait?
- Due date input: date picker and time picker in Compose, or text? Which library if any (kotlinx-datetime planned, not in toml).
- Keep `todo_list` table for later or drop it?
- Is Koin still wanted, or manual wiring until a second module forces it?
- Schema migrations: v1 unreleased, so free to change. Rule starts after first real data.

## 7. Suggested next steps (from README plus code)
1. Merge or fix PR #4. Fix `MainViewController` to pass the database, or accept and note.
2. Todo basics: edit (add repo method for `updateTodo`, use case, UI dialog), trash view (UI on `observeDeleted`, restore), due date and time UI (use `SetTodoDue`).
3. Replace template tests with real ones or delete them.
4. Write ADRs 0004-0010 from the list above.
5. Calendar module (planned next). Then AI shell.

## 8. Confirmed vs inferred
- Confirmed by reading files: all of sections 1-3, ADR list, CI steps, PR state (#4 open, CI success on last run), test list.
- Inferred: iOS break, version currency of the toml, mapTodo gaps, ADR/SQLDelight mismatch wording.
- Not checked: whether the build runs. No Gradle run was done in this session.
