package com.niamniam.kbjy

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DisplayNumbersTest {
    @Test fun formatsNutritionWithoutBinaryFloatingPointNoise() {
        assertEquals("2,9", formatDecimal(2.9000000000000004, english = false))
        assertEquals("1.24", formatDecimal(1.239))
        assertEquals("415", formatDecimal(415.0))
        assertEquals("0", formatDecimal(-0.001))
    }

    @Test fun formatsTheSelectedDiaryDateInTheAppLanguage() {
        val date = LocalDate.of(2026, 12, 6)
        assertEquals("Dec 6, 2026", formatDiaryDate(date, english = true))
        assertTrue(formatDiaryDate(date, english = false).startsWith("6 дек"))
    }
}
