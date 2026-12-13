package com.niamniam.kbjy

import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

internal fun calorieChartTicks(highestCalories: Double): List<Double> {
    val peak = highestCalories.takeIf { it.isFinite() && it > 0 } ?: 0.0
    // Prefer four divisions, adding up to two before doubling the scale.
    val magnitude = 10.0.pow(floor(log10((peak / 6).coerceAtLeast(1.0))))
    var best = Double.POSITIVE_INFINITY
    var divisions = 4
    for (factor in listOf(1.0, 2.0, 2.5, 5.0, 10.0)) {
        val step = factor * magnitude
        for (count in 4..6) {
            if (count * step >= peak && count * step <= best && (count * step).isFinite()) {
                best = count * step
                divisions = count
            }
        }
    }
    if (best.isFinite()) return List(divisions + 1) { it * (best / divisions) }
    return List(5) { it * (peak / 4) }
}
