package com.niamniam.kbjy.data

import kotlin.math.roundToLong

// Diary rows have no food ID. Reconstruct the portion-independent nutrition signature.
data class SearchUsage(
    val name: String, val unit: String, val kcal100: Double, val protein100: Double,
    val fat100: Double, val carbs100: Double, val uses: Int,
)

internal class SearchHistory(rows: List<SearchUsage>) {
    private val counts = rows.associate { it.copy(uses = 0) to it.uses }

    fun count(food: Food): Int {
        if (counts.isEmpty()) return 0
        fun rounded(value: Double) = (value * 10000).roundToLong() / 10000.0
        return counts[SearchUsage(food.name, food.unit, rounded(food.caloriesPer100),
            rounded(food.proteinPer100), rounded(food.fatPer100), rounded(food.carbohydratePer100), 0)] ?: 0
    }
}
