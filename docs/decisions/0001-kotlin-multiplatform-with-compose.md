# 0001 Kotlin Multiplatform with Compose, Android first

Status: accepted
Date: 2026-12-10

## Context
The app should run on Android and later on iOS. The developer knows Java
and Vaadin and wants to learn Kotlin. A PWA was considered, but the data
should live in a real local file and work offline.

## Decision
Use Kotlin Multiplatform with Compose Multiplatform and a shared UI.
Develop and test on Android first. Keep the code iOS-ready.

## Consequences
- One codebase for both platforms, mostly shared UI.
- iOS builds need a Mac and later an Apple developer account.
- A future designer can work via Figma and design tokens.
