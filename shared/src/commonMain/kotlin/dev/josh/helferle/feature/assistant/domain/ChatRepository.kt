package dev.josh.helferle.feature.assistant.domain

import kotlinx.coroutines.flow.Flow

interface ChatRepository {
    fun observeChats(): Flow<List<ChatSummary>>

    suspend fun loadMessages(chatId: String): List<ChatMessage>

    suspend fun insertChat(
        id: String,
        title: String,
        now: Long,
    )

    suspend fun softDeleteChat(
        id: String,
        now: Long,
    )

    suspend fun restoreChat(
        id: String,
        now: Long,
    )

    /** Appends the message and moves the chat to the top of the history. */
    suspend fun insertMessage(
        chatId: String,
        message: ChatMessage,
        now: Long,
    )
}
