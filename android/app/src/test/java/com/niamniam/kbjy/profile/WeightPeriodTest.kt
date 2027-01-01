package com.niamniam.kbjy.profile

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class WeightPeriodTest {
    @Test fun januaryStartsANewMonthButAllKeepsDecember() {
        val today = LocalDate.parse("2027-01-01")
        val december = WeightMeasurement(1, "2026-12-31", 75.0)
        val january = WeightMeasurement(2, "2027-01-01", 74.25)
        val entries = listOf(december, january)
        assertEquals(listOf(january), weightsInPeriod(entries, WeightPeriod.MONTH, today))
        assertEquals(entries, weightsInPeriod(entries, WeightPeriod.ALL, today))
        assertEquals(emptyList<WeightMeasurement>(), weightsInPeriod(listOf(december), WeightPeriod.MONTH, today))
    }

    @Test fun chartBoundsUseRoundStepsAndLeaveRoomForFlatTrends() {
        assertEquals(listOf(71.0, 71.5, 72.0, 72.5, 73.0, 73.5), weightTicks(71.34, 73.04))
        for ((low, high) in listOf(72.0 to 72.0, 74.12 to 74.15, 60.0 to 115.0, 0.01 to 0.02)) {
            val ticks = weightTicks(low, high)
            check(ticks.first() >= 0 && ticks.first() <= low && ticks.last() >= high)
            check(ticks.size in 3..7 && ticks.zipWithNext().all { (a, b) -> b > a })
            if (low == high) check(low > ticks.first() && high < ticks.last())
        }
    }

    @Test fun weekStartsOnMondayAndOrdersMultipleMeasurementsOnSameDay() {
        val values = listOf(
            WeightMeasurement(2, "2026-11-16", 81.4),
            WeightMeasurement(3, "2026-11-15", 82.0),
            WeightMeasurement(1, "2026-11-16", 81.6),
            WeightMeasurement(4, "2026-11-21", 81.2),
        )
        val actual = weightsInPeriod(values, WeightPeriod.WEEK, LocalDate.parse("2026-11-20"))
        assertEquals(listOf(1L, 2L), actual.map { it.id })
        assertEquals(-0.2, actual.last().kilograms - actual.first().kilograms, 0.0001)
    }
}
