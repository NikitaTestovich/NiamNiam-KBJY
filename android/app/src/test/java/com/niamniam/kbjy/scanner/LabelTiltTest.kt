package com.niamniam.kbjy.scanner

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class LabelTiltTest {
    private fun estimate(degrees: Double, count: Int = 6): Double {
        val slope = tan(Math.toRadians(degrees))
        return labelTilt(400, 240) { y, row ->
            for (x in row.indices) {
                val v = y - ((x - 200) * slope).roundToInt() - 48
                row[x] = if (v in 0 until count * 24 && v % 24 < 8 && x % 11 < 8) -16777216 else -1
            }
        }
    }

    @Test fun findsRowsSlantingEitherWay() {
        for (angle in listOf(-8.0, -2.5, 3.75, 7.0)) assertEquals(angle, estimate(angle), 0.35)
    }

    @Test fun ignoresLevelTextBlankImagesAndIsolatedBorders() {
        assertEquals(0.0, estimate(0.0), 0.0)
        assertEquals(0.0, estimate(5.0, 0), 0.0)
        assertEquals(0.0, estimate(-4.0, 1), 0.0)
        assertEquals(0.0, labelTilt(30, 20) { _, _ -> fail() }, 0.0)
    }
}
