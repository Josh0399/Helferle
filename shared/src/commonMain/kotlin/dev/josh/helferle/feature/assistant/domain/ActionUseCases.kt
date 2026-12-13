package dev.josh.helferle.feature.assistant.domain

import dev.josh.helferle.core.ai.AgentToolbox
import dev.josh.helferle.core.model.TimeProvider

/**
 * What the user can do with a card. Each call returns the message with its new state,
 * or unchanged when the card is not in the right state (for example a double tap).
 */
class ActionUseCases(
    private val repository: ChatRepository,
    private val toolbox: AgentToolbox,
    private val time: TimeProvider,
) {
    /** Applies a proposed change. */
    suspend fun confirm(message: ChatMessage): ChatMessage {
        val card = message.card?.takeIf { it.status == ActionStatus.OPEN } ?: return message
        val undoData = toolbox.handler(card.type).apply(card.payload)
        return save(message, card.copy(status = ActionStatus.DONE, undoData = undoData))
    }

    suspend fun discard(message: ChatMessage): ChatMessage {
        val card = message.card?.takeIf { it.status == ActionStatus.OPEN } ?: return message
        return save(message, card.copy(status = ActionStatus.DISCARDED))
    }

    /** Takes back an applied change. */
    suspend fun undo(message: ChatMessage): ChatMessage {
        val card = message.card?.takeIf { it.status == ActionStatus.DONE } ?: return message
        val undoData = card.undoData ?: return message
        toolbox.handler(card.type).undo(card.payload, undoData)
        return save(message, card.copy(status = ActionStatus.UNDONE))
    }

    private suspend fun save(
        message: ChatMessage,
        card: ActionCard,
    ): ChatMessage {
        repository.updateAction(message.id, card.status, card.undoData, time.nowMillis())
        return message.copy(card = card)
    }
}
