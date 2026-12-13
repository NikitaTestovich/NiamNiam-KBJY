package com.niamniam.kbjy

import org.junit.Assert.assertEquals
import org.junit.Test

class CalorieTicksTest {
    @Test
    fun axisUsesRoundedIntervalsAndContainsTheHighestBar() {
        assertEquals(listOf(0.0, 250.0, 500.0, 750.0, 1_000.0), calorieChartTicks(845.6))
        assertEquals(listOf(0.0, 500.0, 1_000.0, 1_500.0, 2_000.0), calorieChartTicks(2_000.0))
        assertEquals(listOf(0.0, 500.0, 1_000.0, 1_500.0, 2_000.0, 2_500.0), calorieChartTicks(2_001.0))
        assertEquals(listOf(0.0, 200.0, 400.0, 600.0, 800.0), calorieChartTicks(640.0))
        assertEquals(listOf(0.0, 10.0, 20.0, 30.0, 40.0), calorieChartTicks(39.0))
    }

    @Test
    fun axisHandlesThresholdsWithoutClippingOrLargeJumps() {
        assertEquals(2500.0, calorieChartTicks(2150.0).last(), 0.0)
        assertEquals(3000.0, calorieChartTicks(2950.0).last(), 0.0)
        for (maximum in 1..9000) {
            val ticks = calorieChartTicks(maximum.toDouble())
            check(ticks.size in 5..7 && ticks.last() >= maximum && ticks.zipWithNext().all { it.second > it.first })
        }
    }

    @Test
    fun largestFinitePeakDoesNotProduceInfiniteTicks() {
        val ticks = calorieChartTicks(Double.MAX_VALUE)
        check(ticks.all(Double::isFinite))
        assertEquals(Double.MAX_VALUE, ticks.last(), 0.0)
    }

    @Test
    fun zeroCaloriesStillHaveAnAxis() {
        assertEquals(listOf(0.0, 1.0, 2.0, 3.0, 4.0), calorieChartTicks(0.0))
        assertEquals(calorieChartTicks(0.0), calorieChartTicks(Double.NaN))
    }
}
