package dev.josh.helferle.core.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class FanMenuTest {
    @Test
    fun singleButtonSitsOnTheDiagonal() {
        assertEquals(135.0, fanAngleDegrees(0, 1))
    }

    @Test
    fun buttonsSpreadFromUpToLeft() {
        assertEquals(listOf(90.0, 135.0, 180.0), (0..2).map { fanAngleDegrees(it, 3) })
    }
}
