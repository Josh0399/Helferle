# Helferle

Your private, offline-first little helper: a modular personal assistant for
todos, calendar, shopping, cookbook, food tracking and workouts, with an
optional AI chat on top.

## Principles

- **Local-first:** all data lives in one SQLite file on the device.
- **Private:** nothing leaves the device unless you decide so. The AI is
  off by default.
- **Offline:** every core feature works without internet.
- **Simple modules:** each add-on stays small and independent.
- **AI is optional:** the app works completely without it. UI and AI use
  the same use cases.

## Status

Early development. Phase 0 (project setup, formatting, CI) is done.
The first module, todos, works on Android: add, edit, complete, due date
and time, priority, trash with restore.
Shopping lists work too: several lists, items with amount and unit,
"Shopping done" clears the list into the trash, with undo.
The app opens on a chat-style start screen; a menu button in the bottom
right opens the tools. The chat can talk to Claude if you turn AI on. It
cannot read or change your data yet.

## Tech stack

Kotlin Multiplatform, Compose Multiplatform (Android first, iOS later),
SQLite via SQLDelight, kotlinx-datetime, GitHub Actions.

## Build and run

Requirements: Android Studio (current stable), JDK 17.

    git clone <repo-url>
    ./gradlew spotlessCheck
    ./gradlew :shared:testAndroidHostTest
    ./gradlew :androidApp:assembleDebug

Run the `androidApp` configuration from Android Studio to start the app on
a device or emulator.

## AI chat (optional)

Create an API key in the Claude Console (billed per use), then open the gear
icon in the app, turn on AI chat and paste the key there. Never put the key
in the repository.

## Code style

Spotless with ktlint. Fix formatting with `./gradlew spotlessApply`.

## Documentation

Architecture decisions are in [docs/decisions](docs/decisions).
