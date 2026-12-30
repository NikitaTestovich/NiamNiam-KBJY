package com.niamniam.kbjy.scanner

import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StripedEanTest {
    private val width = 230

    private fun strip(value: String, reverse: Boolean = false): ByteArray {
        val bars = MultiFormatWriter().encode(value, BarcodeFormat.EAN_13, width, 1)
        return ByteArray(width * 3) { i ->
            val x = if (reverse) width - 1 - i % width else i % width
            // Simulate ink loss at the right edge of each black run.
            if (bars[x, 0] && bars[x + 1, 0]) 0 else -1
        }
    }

    @Test fun recoversThinBarsInEitherDirection() {
        for (reverse in listOf(false, true)) {
            val strip = strip("4006381333931", reverse)
            assertEquals("4006381333931", readStripedEan(strip + strip, width, 6))
        }
    }

    @Test fun aSingleStripOrTwoDifferentNumbersCannotConfirmAProduct() {
        val first = strip("4006381333931")
        assertNull(readStripedEan(first + ByteArray(first.size) { -1 }, width, 6))
        assertNull(readStripedEan(first + strip("5901234123457"), width, 6))
    }
}
