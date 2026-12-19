package com.niamniam.kbjy.data

import java.time.LocalDate

internal fun String.mealId(): String = if (this == "Обед") "lunch" else this

internal fun DiaryEntry.movedTo(date: LocalDate, meal: String): DiaryEntry =
    copy(date = date.toString(), meal = if (isWaterEntry()) this.meal else meal.mealId())

internal const val WATER_MEAL = "water"

internal fun DiaryEntry.hasNoNutrition(): Boolean =
    calories == 0.0 && protein == 0.0 && fat == 0.0 && carbohydrate == 0.0

internal fun DiaryEntry.isWaterEntry(): Boolean = meal == WATER_MEAL || (
    drinkMl > 0 && hasNoNutrition() &&
        name.trim().lowercase() in setOf("вода", "water")
)
