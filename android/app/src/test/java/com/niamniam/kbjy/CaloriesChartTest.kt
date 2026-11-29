package com.niamniam.kbjy

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class CaloriesChartTest {
    @Test
    fun lastWeekSpansMonthAndPreservesMissingAndZeroDays() {
        val today = LocalDate.of(2026, 3, 3)
        val days = CaloriesPeriod.lastWeek(today).dates()
        val totals = mapOf(today.minusDays(1) to 0.0, today to 1250.5)
        assertEquals(LocalDate.of(2026, 2, 25), days.first())
        assertEquals(today, days.last())
        assertEquals(listOf(null, null, null, null, null, 0.0, 1250.5), days.map(totals::get))
    }

    @Test
    fun customPeriodAllowsSixMonthsAndRejectsFutureAndInvertedDates() {
        val today = LocalDate.of(2026, 11, 29)
        val edge = today.minusMonths(6)
        assertTrue(CaloriesPeriod(edge, today).isValid(today))
        assertFalse(CaloriesPeriod(edge.minusDays(1), today).isValid(today))
        assertFalse(CaloriesPeriod(today, today.plusDays(1)).isValid(today))
        assertFalse(CaloriesPeriod(today, edge).isValid(today))
    }
}
