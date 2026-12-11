package dev.josh.helferle.core.model

import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

fun interface IdGenerator {
    fun newId(): String
}

fun interface TimeProvider {
    fun nowMillis(): Long
}

object RandomIdGenerator : IdGenerator {
    override fun newId(): String = Uuid.random().toString()
}

object SystemTimeProvider : TimeProvider {
    override fun nowMillis(): Long = Clock.System.now().toEpochMilliseconds()
}
