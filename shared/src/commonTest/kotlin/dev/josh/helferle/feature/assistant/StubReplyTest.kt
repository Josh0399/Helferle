package dev.josh.helferle.feature.assistant

import dev.josh.helferle.feature.assistant.domain.FALLBACK_REPLY
import dev.josh.helferle.feature.assistant.domain.stubReply
import dev.josh.helferle.feature.assistant.ui.AssistantViewModel
import kotlin.test.Test
import kotlin.test.assertEquals

class StubReplyTest {
    @Test
    fun hiIsAnsweredWithHi() {
        assertEquals("hi", stubReply("hi"))
        assertEquals("hi", stubReply("  Hi "))
        assertEquals("hi", stubReply("HI"))
    }

    @Test
    fun otherInputGetsTheFallback() {
        assertEquals(FALLBACK_REPLY, stubReply("hello"))
        assertEquals(FALLBACK_REPLY, stubReply("hi there"))
    }

    @Test
    fun sendAddsUserMessageAndReply() {
        val viewModel = AssistantViewModel()
        viewModel.send(" hi ")
        viewModel.send("   ")

        val messages = viewModel.messages.value
        assertEquals(listOf("hi" to true, "hi" to false), messages.map { it.text to it.fromUser })
        assertEquals(listOf(0, 1), messages.map { it.id })
    }
}
