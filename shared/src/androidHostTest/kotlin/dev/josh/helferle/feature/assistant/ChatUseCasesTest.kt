package dev.josh.helferle.feature.assistant

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.josh.helferle.core.database.HelferleDatabase
import dev.josh.helferle.core.model.RandomIdGenerator
import dev.josh.helferle.core.model.TimeProvider
import dev.josh.helferle.feature.assistant.data.SqlDelightChatRepository
import dev.josh.helferle.feature.assistant.domain.ChatMessage
import dev.josh.helferle.feature.assistant.domain.ChatUseCases
import dev.josh.helferle.feature.assistant.domain.MessageOrigin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChatUseCasesTest {
    private val driver =
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { HelferleDatabase.Schema.create(it) }
    private var now = 0L
    private val chats =
        ChatUseCases(
            SqlDelightChatRepository(HelferleDatabase(driver)),
            RandomIdGenerator,
            TimeProvider { now },
        )

    private fun message(
        text: String,
        fromUser: Boolean = true,
    ) = ChatMessage(RandomIdGenerator.newId(), text, fromUser, MessageOrigin.LOCAL)

    @Test
    fun firstMessageCreatesOneChatAndKeepsTheOrder() =
        runTest {
            val id = chats.addMessage(null, message("Plan dinner"))
            val sameId = chats.addMessage(id, message("hi", fromUser = false))

            assertEquals(id, sameId)
            assertEquals(listOf(id), chats.observeChats().first().map { it.id })
            assertEquals(listOf("Plan dinner", "hi"), chats.loadMessages(id).map { it.text })
        }

    @Test
    fun titleComesFromTheFirstMessageAndStaysShort() =
        runTest {
            val id = chats.addMessage(null, message("Plan dinner " + "very ".repeat(40)))
            chats.addMessage(id, message("Something else"))

            val title =
                chats
                    .observeChats()
                    .first()
                    .single()
                    .title
            assertTrue(title.startsWith("Plan dinner"), title)
            assertTrue(title.length <= 60, title)
        }

    @Test
    fun aDeletedChatLeavesTheHistoryAndCanBeRestored() =
        runTest {
            now = 1
            val older = chats.addMessage(null, message("older"))
            now = 2
            val newer = chats.addMessage(null, message("newer"))

            now = 3
            chats.deleteChat(older)
            assertEquals(listOf(newer), chats.observeChats().first().map { it.id })

            chats.restoreChat(older)
            assertEquals(listOf(newer, older), chats.observeChats().first().map { it.id })
            assertEquals(listOf("older"), chats.loadMessages(older).map { it.text })
        }

    @Test
    fun theLastUsedChatIsFirst() =
        runTest {
            now = 1
            val older = chats.addMessage(null, message("older"))
            now = 2
            val newer = chats.addMessage(null, message("newer"))
            assertEquals(listOf(newer, older), chats.observeChats().first().map { it.id })

            now = 3
            chats.addMessage(older, message("again"))

            assertEquals(listOf(older, newer), chats.observeChats().first().map { it.id })
        }
}
