# 0015 AI provider and API key stored on the device

Status: proposed
Date: 2026-12-12

## Context
The AI chat (roadmap phase 4) calls a cloud model. Josh wants to start with
Claude and test with a separate test account. The key must not end up in the
repo (CLAUDE.md, ADR 0006), and nothing leaves the device unless the user
chooses it.

## Proposed decision
- First provider: Anthropic Claude, behind an `LlmProvider` interface, so other
  providers can be added later without touching use cases.
- The user enters the API key in the app settings. It is stored on the device
  only (Android: encrypted storage if practical; otherwise plain app-private
  storage, noted as a known gap, since encryption is postponed, ADR 0007).
- No key is ever in source, `local.properties`, CI secrets or the repo.
- AI stays off until the user turns it on and enters a key (ADR 0006).
- Before the first request, the app shows what is sent and to which provider.

## Open
- Which storage API to use on Android and whether it needs a library (verify before choosing).
- Billing: whether the test account uses the API plan or another plan (verify with the provider's docs).
- Whether to make a stub provider for tests, so CI never needs a key.
