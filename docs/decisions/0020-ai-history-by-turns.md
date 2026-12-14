# 0020 The AI history is cut by turns, not by messages

Status: accepted
Date: 2026-12-14

## Context
ADR 0015 sends at most the newest 10 messages. Since the agent (ADR 0016), every
change is a card, and each card counted as one of those 10. One request with
several changes pushed most of the conversation out, and the model lost context.
Tool calls and results were never the cause: they are only sent during the turn
that made them.

## Decision
- A turn is one user message and everything that answered it.
- The last 10 turns are sent, the current one included.
- The cards of one answer are merged into one record line. It is still sent only
  while data access is on.
- Tool calls and results of earlier turns stay out. The model reads current data
  with a tool when it needs it.

This replaces the limit in ADR 0015.

## Consequences
- Requests can be somewhat larger than before. With Haiku the difference is small.
- A very long single message is still sent in full. A limit by tokens would need
  counting, which is not worth it yet.
