# 0009 Time handling

Status: accepted
Date: 2026-12-11

## Context
The app stores two kinds of time: moments when something happened
(created, updated, completed) and calendar dates a person picks (a todo
due on 31 December). They behave differently when the time zone changes.

## Decision
- **Moments** are UTC epoch milliseconds in `INTEGER` columns (ADR 0003),
  read through `TimeProvider` so tests can fake the clock.
- **Calendar dates and times** are local values without a time zone:
  `LocalDate` and `LocalTime` from kotlinx-datetime in the domain, stored
  as ISO text (`2026-12-31`, `09:00`). A todo due "31 December" stays due
  on 31 December after travel.
- "Today" is computed from the system clock and the device time zone, only
  in the UI layer.
- kotlinx-datetime is the date library on all platforms.

## Consequences
- ISO text sorts correctly in SQL without conversion.
- Domain code uses typed values, never raw strings.
- Reminders or events tied to an exact moment (calendar module) may need
  a time zone column later; that is decided when the calendar starts.
