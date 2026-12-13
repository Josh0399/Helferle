package dev.josh.helferle.feature.assistant.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import dev.josh.helferle.core.database.HelferleDatabase
import dev.josh.helferle.feature.assistant.domain.ChatMessage
import dev.josh.helferle.feature.assistant.domain.ChatRepository
import dev.josh.helferle.feature.assistant.domain.ChatSummary
import dev.josh.helferle.feature.assistant.domain.MessageOrigin
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class SqlDelightChatRepository(
    database: HelferleDatabase,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ChatRepository {
    private val queries = database.chatQueries

    override fun observeChats(): Flow<List<ChatSummary>> =
        queries.selectActiveChats(::ChatSummary).asFlow().mapToList(dispatcher)

    override suspend fun loadMessages(chatId: String): List<ChatMessage> =
        withContext(dispatcher) {
            queries
                .selectMessages(chatId) { id, fromUser, text, origin ->
                    ChatMessage(id, text, fromUser != 0L, MessageOrigin.fromCode(origin))
                }.executeAsList()
        }

    override suspend fun insertChat(
        id: String,
        title: String,
        now: Long,
    ) = withContext(dispatcher) {
        queries.insertChat(id = id, title = title, created_at = now, updated_at = now)
        Unit
    }

    override suspend fun softDeleteChat(
        id: String,
        now: Long,
    ) = withContext(dispatcher) {
        queries.softDeleteChat(deleted_at = now, updated_at = now, id = id)
        Unit
    }

    override suspend fun restoreChat(
        id: String,
        now: Long,
    ) = withContext(dispatcher) {
        queries.restoreChat(updated_at = now, id = id)
        Unit
    }

    override suspend fun insertMessage(
        chatId: String,
        message: ChatMessage,
        now: Long,
    ) = withContext(dispatcher) {
        queries.transaction {
            queries.insertMessage(
                id = message.id,
                chat_id = chatId,
                from_user = if (message.fromUser) 1L else 0L,
                text = message.text,
                origin = message.origin.code,
                created_at = now,
                updated_at = now,
            )
            queries.touchChat(updated_at = now, id = chatId)
        }
    }
}
