package dev.josh.helferle.feature.shopping.receipt

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LiveCameraTest {
    @Test
    fun aBarcodeIsEightToFourteenDigits() {
        assertTrue(isBarcodeNumber("4000417025005"))
        assertTrue(isBarcodeNumber("96385074"))
        assertFalse(isBarcodeNumber("1234567"))
        assertFalse(isBarcodeNumber("123456789012345"))
    }

    @Test
    fun anythingElseThanDigitsIsNotABarcodeNumber() {
        assertFalse(isBarcodeNumber("40004170250AB"))
        assertFalse(isBarcodeNumber("4000 4170 2500"))
        assertFalse(isBarcodeNumber(""))
    }
}
