package dev.josh.helferle.core.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class FanMenuTest {
    @Test
    fun singleButtonSitsInTheMiddle() {
        assertEquals(127.5, fanAngleDegrees(0, 1))
    }

    @Test
    fun buttonsSpreadFromUpToUpperLeft() {
        assertEquals(listOf(90.0, 115.0, 140.0, 165.0), (0..3).map { fanAngleDegrees(it, 4) })
    }
}
