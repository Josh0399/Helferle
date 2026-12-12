package dev.josh.helferle.core.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class FanMenuTest {
    @Test
    fun singleButtonSitsInTheMiddle() {
        assertEquals(120.0, fanAngleDegrees(0, 1))
    }

    @Test
    fun buttonsSpreadFromUpToUpperLeft() {
        assertEquals(listOf(90.0, 120.0, 150.0), (0..2).map { fanAngleDegrees(it, 3) })
    }
}
