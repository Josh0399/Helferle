package dev.josh.helferle.feature.assistant

import dev.josh.helferle.feature.assistant.domain.FALLBACK_REPLY
import dev.josh.helferle.feature.assistant.domain.stubReply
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
}
