# 0018 The shopping trash is the memory

Status: accepted
Date: 2026-12-13

## Context
The same things are bought again and again, often with a brand or variant in the
name ("Milk 3.8"). Retyping them is work, and every "Shopping done" added another
copy of each item to the trash.

## Decision
- The trashed items of a list are its memory. No new table. Each list has its own.
- Two names are the same if they only differ in case or spacing. Typos are
  different items.
- One rule for every way of adding (UI and AI), in `AddShoppingItem`: an open
  item with that name gets its amount raised and is unchecked; otherwise a
  remembered item comes back with its spelling and unit; otherwise it is new.
- The amount of a remembered item starts at 1 unless one is given.
- Typing suggests remembered names that have a word starting with the text.
- The trash shows each name once and nothing that is on the list. "Delete
  forever" forgets every row of a name; "Empty trash" forgets the whole list's
  memory.

## Consequences
- Emptying the trash now loses something useful; it still asks first.
- Names are compared in Kotlin, because SQLite only lowercases ASCII.
- Undoing the add of a new item leaves it in the memory, since the AI never hard
  deletes.
- Renaming an item can still create two with the same name in the UI.
