# 0038 An AI answer keeps loading when the app is minimized, and calories follow from macros

Status: accepted
Date: 2026-12-19

## Context
Josh sends a long question and leaves the app. Back in the chat the answer is "No connection. Check your internet and
try again." The request ran in the ViewModel's scope, which survives, but Android cuts the network of an app that is in
the background and does nothing visible. The same session also settled how daily goals are calculated.

## Decision
- **A foreground service for the length of one turn.** `BackgroundWork` (commonMain, `begin`/`end`, `during { }`) is
  called by `AssistantViewModel.send` around `agent.run`. On Android, `AndroidBackgroundWork` starts
  `ChatKeepAliveService` with the type `dataSync` and stops it when the turn ends, however it ends. Overlapping uses are
  counted. iOS and the tests use `BackgroundWork.None`.
- The service does no work. Its low-priority notification ("Waiting for the AI's answer") is what keeps the app
  alive. It calls `startForeground` in `onCreate`, is not sticky, and stops itself in `onTimeout` (Android 15 allows
  `dataSync` 6 hours in 24, the AI needs seconds to minutes).
- `dataSync` over `shortService`: a tool loop can take more than the 3 minutes of a short service. Over WorkManager: an
  expedited job would have to be passed the whole turn and its tools, while the foreground service just keeps the
  running coroutine alive.
- No notification permission is asked for. Without it the service still runs; only the notification is hidden.
- If Android refuses the start, the answer loads as before and may fail with "No connection" when the user leaves.
- **Calories follow from the macros.** With protein, carbs and fat all set, the calorie goal is
  `4 * protein + 4 * carbs + 9 * fat`, calculated in `Goals.validated()`, so the dialog and the AI get the same
  result. The dialog shows the field read-only. With a macro missing the sum would be too low to be a goal, so the
  calories stay as typed.
- The AI has a write tool `food_set_goals` (confirmation card, undo). It changes only what is given. It does not
  accept calories on their own once all three macros are set, and tells the AI to change the macros instead.

## Consequences
- While an answer loads, a notification is visible, also with the app open.
- A process that Android kills still loses the answer. The service does not make the answer survive that.
- Goals saved before this change keep their typed calories until they are saved again with all three macros.
