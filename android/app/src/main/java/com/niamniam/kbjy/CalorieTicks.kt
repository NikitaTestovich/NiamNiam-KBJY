package com.niamniam.kbjy

import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

internal fun calorieChartTicks(highestCalories: Double): List<Double> {
    val intervalCount = 4
    val minimumStep = ((highestCalories.takeIf(Double::isFinite) ?: 0.0) / intervalCount).coerceAtLeast(1.0)
    val magnitude = 10.0.pow(floor(log10(minimumStep)))
    val normalizedStep = minimumStep / magnitude
    val roundedStep = when {
        normalizedStep <= 1.0 -> 1.0
        normalizedStep <= 2.0 -> 2.0
        normalizedStep <= 2.5 -> 2.5
        normalizedStep <= 5.0 -> 5.0
        else -> 10.0
    }
    val step = (roundedStep * magnitude).coerceIn(minimumStep, Double.MAX_VALUE / intervalCount)
    return List(intervalCount + 1) { it * step }
}
