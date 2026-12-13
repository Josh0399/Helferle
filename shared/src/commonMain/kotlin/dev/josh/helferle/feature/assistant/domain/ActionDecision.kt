package dev.josh.helferle.feature.assistant.domain

enum class ActionDecision {
    /** Apply now and show a done card with Undo. */
    APPLY,

    /** Show a card and wait for the user. */
    PROPOSE,

    /** Do nothing and tell the model that there are too many changes. */
    REJECT,
}

/**
 * Decides what happens to a change the model asked for (ADR 0006, 0016). Deletes count like
 * any other change: they are soft deletes, so the trash brings them back.
 *
 * @param autoMode the user allows changes without asking
 * @param actionsSoFar changes already applied or proposed for this message
 * @param maxActions the user's limit of changes per message
 */
fun decideAction(
    autoMode: Boolean,
    actionsSoFar: Int,
    maxActions: Int,
): ActionDecision =
    when {
        actionsSoFar >= maxActions -> ActionDecision.REJECT
        autoMode -> ActionDecision.APPLY
        else -> ActionDecision.PROPOSE
    }
