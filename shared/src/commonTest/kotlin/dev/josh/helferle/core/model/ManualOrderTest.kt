package dev.josh.helferle.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class ManualOrderTest {
    private val list = listOf(row("a", 1.0), row("b", 2.0), row("c", 3.0))

    private fun row(
        id: String,
        key: Double,
        movable: Boolean = true,
    ) = Ordered(id, key, movable)

    @Test
    fun movesBetweenTwoRows() {
        assertEquals(mapOf("c" to 1.5), keysAfterMove(list, "c", afterId = "a"))
    }

    @Test
    fun movesToTheTopAndTheBottom() {
        assertEquals(mapOf("c" to 0.0), keysAfterMove(list, "c", afterId = null))
        assertEquals(mapOf("a" to 4.0), keysAfterMove(list, "a", afterId = "c"))
    }

    @Test
    fun rowsThatCannotMoveAreNotNeighbours() {
        val withDone = listOf(row("a", 1.0), row("done", 2.0, movable = false), row("b", 3.0))

        assertEquals(mapOf("b" to 0.0), keysAfterMove(withDone, "b", afterId = null))
        assertEquals(emptyMap(), keysAfterMove(withDone, "done", afterId = null))
    }

    @Test
    fun renumbersEveryRowWhenThereIsNoRoomLeft() {
        val next = 1.0.let { Double.fromBits(it.toBits() + 1) }
        val tight = listOf(row("a", 1.0), row("done", 1.0, movable = false), row("b", next), row("c", 9.0))

        val keys = keysAfterMove(tight, "c", afterId = "a")

        assertEquals(mapOf("a" to 1.0, "c" to 2.0, "done" to 3.0, "b" to 4.0), keys)
    }

    @Test
    fun nothingToDoForAnUnknownRowOrAnchor() {
        assertEquals(emptyMap(), keysAfterMove(list, "x", afterId = null))
        assertEquals(emptyMap(), keysAfterMove(list, "a", afterId = "x"))
        assertEquals(emptyMap(), keysAfterMove(listOf(row("a", 1.0)), "a", afterId = null))
    }
}
