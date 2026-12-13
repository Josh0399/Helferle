package dev.josh.helferle.feature.assistant.domain

/** The most changes the model may ask for while answering one message. */
const val MAX_ACTIONS_PER_TURN = 5

enum class ActionDecision {
    /** Apply now and show a done card with Undo. */
    APPLY,

    /** Show a card and wait for the user. */
    PROPOSE,

    /** Do nothing and tell the model that there are too many changes. */
    REJECT,
}

/**
 * Decides what happens to a change the model asked for (ADR 0006, 0016).
 *
 * @param autoMode the user allows changes without asking
 * @param destructive the change deletes something
 * @param actionsSoFar changes already applied or proposed for this message
 */
fun decideAction(
    autoMode: Boolean,
    destructive: Boolean,
    actionsSoFar: Int,
): ActionDecision {
    if (actionsSoFar < MAX_ACTIONS_PER_TURN) {
        if (destructive) {
            return ActionDecision.PROPOSE
        }
        return if (autoMode) ActionDecision.APPLY else ActionDecision.PROPOSE
    }
    return ActionDecision.REJECT
}
