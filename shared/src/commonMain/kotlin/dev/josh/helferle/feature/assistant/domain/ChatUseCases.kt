package dev.josh.helferle.feature.assistant.domain

import dev.josh.helferle.core.model.IdGenerator
import dev.josh.helferle.core.model.TimeProvider
import kotlinx.coroutines.flow.Flow

/** All chat history use cases, wired from one repository (same pattern as ShoppingUseCases). */
class ChatUseCases(
    repository: ChatRepository,
    ids: IdGenerator,
    time: TimeProvider,
) {
    val observeChats = ObserveChats(repository)
    val loadMessages = LoadChatMessages(repository)
    val addMessage = AddChatMessage(repository, ids, time)
    val deleteChat = DeleteChat(repository, time)
    val restoreChat = RestoreChat(repository, time)
}

class ObserveChats(
    private val repository: ChatRepository,
) {
    operator fun invoke(): Flow<List<ChatSummary>> = repository.observeChats()
}

class LoadChatMessages(
    private val repository: ChatRepository,
) {
    suspend operator fun invoke(chatId: String): List<ChatMessage> = repository.loadMessages(chatId)
}

/** Soft delete: the chat leaves the history and can be restored. */
class DeleteChat(
    private val repository: ChatRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(chatId: String) = repository.softDeleteChat(chatId, time.nowMillis())
}

class RestoreChat(
    private val repository: ChatRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(chatId: String) = repository.restoreChat(chatId, time.nowMillis())
}

class AddChatMessage(
    private val repository: ChatRepository,
    private val ids: IdGenerator,
    private val time: TimeProvider,
) {
    /**
     * Saves [message] and returns the id of its chat.
     * A null [chatId] means this is the first message, so the chat does not exist yet.
     */
    suspend operator fun invoke(
        chatId: String?,
        message: ChatMessage,
    ): String {
        val id =
            chatId ?: ids.newId().also { id ->
                repository.insertChat(
                    id,
                    message.text
                        .replace("\n", " ")
                        .trim()
                        .take(40),
                    time.nowMillis(),
                )
            }
        repository.insertMessage(id, message, time.nowMillis())
        return id
    }
}
