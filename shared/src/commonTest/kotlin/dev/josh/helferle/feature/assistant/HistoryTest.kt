package dev.josh.helferle.feature.assistant

import dev.josh.helferle.feature.assistant.domain.LlmMessage
import dev.josh.helferle.feature.assistant.domain.LlmRole
import dev.josh.helferle.feature.assistant.domain.trimHistory
import kotlin.test.Test
import kotlin.test.assertEquals

class HistoryTest {
    /** "q0, a0, q1, a1, ...": even positions are the user, odd ones the assistant. */
    private fun chat(size: Int) =
        List(size) {
            val fromUser = it % 2 == 0
            LlmMessage.Chat(if (fromUser) LlmRole.USER else LlmRole.ASSISTANT, (if (fromUser) "q" else "a") + it / 2)
        }

    private fun texts(history: List<LlmMessage.Chat>) = history.map { it.text }

    @Test
    fun shortHistoryStaysAsItIs() {
        assertEquals(chat(3), trimHistory(chat(3), maxMessages = 4))
        assertEquals(emptyList(), trimHistory(emptyList(), maxMessages = 4))
    }

    @Test
    fun keepsTheNewestMessages() {
        assertEquals(listOf("q1", "a1", "q2"), texts(trimHistory(chat(5), maxMessages = 3)))
    }

    @Test
    fun doesNotStartWithAnAnswer() {
        assertEquals(listOf("q1", "a1", "q2"), texts(trimHistory(chat(5), maxMessages = 4)))
    }
}
