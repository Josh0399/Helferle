package dev.josh.helferle.core.model

import kotlin.time.Clock
import kotlin.uuid.Uuid

fun interface IdGenerator {
    fun newId(): String
}

/** Current time as UTC epoch milliseconds (ADR 0003). An interface, so tests can fake the clock. */
fun interface TimeProvider {
    fun nowMillis(): Long
}

object RandomIdGenerator : IdGenerator {
    override fun newId(): String = Uuid.random().toString()
}

object SystemTimeProvider : TimeProvider {
    override fun nowMillis(): Long = Clock.System.now().toEpochMilliseconds()
}
