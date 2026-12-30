package com.niamniam.kbjy.scanner

import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import com.google.zxing.common.BitMatrix
import org.junit.Assert.*
import org.junit.Test

class SlantedEanTest {
    private fun fixture(value: String, slope: Int, vertical: Boolean, reverse: Boolean, depth: Int): BitMatrix {
        val format = if (value.length == 8) BarcodeFormat.EAN_8 else BarcodeFormat.EAN_13
        val bars = MultiFormatWriter().encode(value, format, 210, 1)
        val image = BitMatrix(300, 300)
        for (x in 0 until bars.width) {
            if (!bars[if (reverse) bars.width - 1 - x else x, 0]) continue
            val u = x + 45
            for (i in 0 until depth) {
                val v = 150 + (u - 150) * slope / 8 + i - depth / 2
                if (vertical) image.set(v, u) else image.set(u, v)
            }
        }
        return image
    }

    @Test fun smallTiltedAndReversedCodes() {
        for (value in listOf("96385074", "4006381333931")) {
            for (slope in listOf(-5, 0, 3, 8)) for (vertical in listOf(true, false)) {
                val image = fixture(value, slope, vertical, slope <= 0, 20)
                assertEquals(value, slantedEan(image) { 0L })
            }
        }
    }

    @Test fun oneLineCannotConfirmAndTimeoutStopsSearch() {
        val thin = fixture("4006381333931", 4, false, false, 1)
        assertNull(slantedEan(thin) { 0L })
        val good = fixture("96385074", 0, false, false, 32)
        var calls = 0
        assertNull(slantedEan(good) { calls++ * 150_000_000L })
        assertEquals(2, calls)
    }
}
