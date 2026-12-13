# 0017 Chat history stored on the device

Status: accepted
Date: 2026-12-13

## Context
The chat lived only in memory and was lost when the app process ended. Josh
wants to reopen and continue old chats.

## Decision
- Chats are stored in the app's SQLite file (`chat`, `chat_message`).
- Each message is saved as it is added. A chat starts to exist with its first
  message and is titled after it.
- A new chat begins with the "New chat" button or an app restart.
- Each message records its origin: `ai`, `local` or `error`. Only `ai` messages
  are ever sent to the model (ADR 0015), also after reopening a chat.

## Consequences
- Chat text, including messages typed while AI is off, is stored in plain text
  (ADR 0007).
- It is part of the Android backup, like todos and lists.
- Deleting a chat (swipe in the history) is a soft delete with Undo. There is no
  trash screen, so afterwards the text stays in the database, hidden. A real
  "delete forever" is needed before a release.
