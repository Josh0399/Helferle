# 0015 AI provider and API key stored on the device

Status: accepted
Date: 2026-12-12

## Context
The AI chat (roadmap phase 4) calls a cloud model. Josh wants to start with
Claude and test with a separate test account. The key must not end up in the
repo (CLAUDE.md, ADR 0006), and nothing leaves the device unless the user
chooses it.

## Decision
- First provider: Anthropic Claude, behind an `LlmProvider` interface, so other
  providers can be added later without touching use cases.
- Plain HTTP with Ktor in `commonMain`, so Android and iOS share one
  implementation. The official Java SDK would have covered Android only.
- Model `claude-haiku-5-5` (cheapest), one constant in `ClaudeProvider`.
- The user enters the API key in the app settings. It is stored on the device
  only, outside the database: Android app-private `SharedPreferences`, excluded
  from backup and device transfer; iOS `NSUserDefaults`.
- No key is ever in source, `local.properties`, CI secrets or the repo. Tests
  use a fake provider or Ktor's `MockEngine`.
- AI stays off until the user turns it on (ADR 0006). Turning it on shows what
  is sent and to which provider.
- Only messages typed while AI is on are sent, at most the newest 10.
  (The limit is now 10 turns, see ADR 0020.)

## Consequences
- Request and response types are maintained by hand.
- The key is stored in plain text, a known gap while encryption is postponed
  (ADR 0007). Move it to the Keychain before an iOS release.
- API use is billed in the Claude Console, separately from a claude.ai plan.
