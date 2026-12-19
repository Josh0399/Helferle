# CLAUDE.md

## Project

Helferle is a private, offline-first personal assistant for Android (iOS later).
Modules: todos, calendar, shopping, cookbook, food tracking, workouts, and an
optional AI chat that works across all modules. Built with Kotlin Multiplatform,
Compose Multiplatform and SQLDelight, with one SQLite file on the device.
The repo is private and the app is a learning project that may be released later.

## Read first

- `docs/helferle-project-state.md`: current status, repo layout, versions, gotchas, open questions.
- `docs/decisions/`: architecture decisions (ADRs). Check here before changing a decision.

## Principles to protect

1. Local-first and private. Nothing leaves the device unless the user chooses. AI is off by default.
2. Simple, small modules. No over-engineering. Add structure only when a second use forces it.
3. UI and AI call the same use cases. The AI never touches the database directly.
4. Safety by design: soft delete, audit log, confirmation for destructive actions (except soft deletes in AI auto mode, ADR 0006), no AI hard deletes.
5. Sync-ready schema: UUID ids, `created_at`, `updated_at`, `deleted_at`, UTC epoch ms.
6. Small commits, green CI, ADRs for decisions. Branch from an updated `master`, merge via pull request.
7. Near-zero cost. Prefer free tools and mention costs before suggesting paid options.
8. Encryption is postponed on purpose. Do not start encryption work.

## Working style with Josh

- Josh is a Java full-stack developer (Spring/Vaadin background) learning Kotlin, KMP and Compose.
- Give concrete, ordered steps with exact file paths and commands.
- Explain the why briefly, using Java/Spring analogies when they help.
- Let Josh write some code himself, then review it. Do not hand over everything.
- Do not run interactive UI tests (emulator, app). Give Josh a list of edge cases; Josh tests and reports back.
- Keep replies short and structured. Avoid long essays unless asked.
- Answer in the language Josh writes in (English or German).
- Verify fast-moving versions (AGP, Gradle, Kotlin, Compose, SQLDelight) with docs or search. Never invent versions, plugin ids or API names.
- Ask only the clarifying questions that matter. Push back politely on over-engineering and risky shortcuts.
- Do not add features that were not asked for. Offer them as ideas instead.

## Environment

- Josh works on Windows with Android Studio and PowerShell. Use `.\gradlew ...` style commands in instructions.
- Build and test locally: `.\gradlew spotlessCheck`, `.\gradlew :shared:testAndroidHostTest`, `.\gradlew :androidApp:assembleDebug`.
- Never put secrets (API keys, tokens) in the repository.

## Scripts and repeated work

- If the same step is done a second time, or a script would be reused, write a script instead of repeating it by hand.
- Scripts that belong to the project go into `tools/` and are committed (example: `tools/bls-to-csv.ps1`).
- Personal helpers that only Josh needs become a skill (`SKILL.md` plus the script). Write them to
  `D:\Josh\dev\temp\<skill-name>\` and hand them over in the reply; Josh moves them into his skill folder himself.

## Session end

At the end of a longer work session, offer a short update for the "Current status" section of `docs/helferle-project-state.md`.
