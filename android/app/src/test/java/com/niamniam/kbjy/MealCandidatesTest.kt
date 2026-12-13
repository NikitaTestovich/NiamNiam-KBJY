package com.niamniam.kbjy

import com.niamniam.kbjy.data.DiaryEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class MealCandidatesTest {
    private val lunch = DiaryEntry(1, "2026-12-10", "lunch", "Рис", 150.0, "г", 180.0, 3.0, 0.5, 40.0)
    private val day = "2026-12-12"

    @Test fun previousMealKeepsPortionsAndDrinksButSkipsWaterAndDestination() {
        val rice = lunch.copy(id = 2, date = "2026-12-11")
        val milk = rice.copy(id = 3, name = "Молоко", unit = "мл", drinkMl = 150.0)
        val water = milk.copy(id = 4, name = "Вода", calories = 0.0, protein = 0.0, fat = 0.0, carbohydrate = 0.0)
        val rows = listOf(lunch, rice, milk, water, rice.copy(id = 5, meal = "dinner"), lunch.copy(id = 6, date = day))
        assertEquals(listOf(rice, milk), mealCandidates(rows, day, "lunch", true))
        assertEquals(emptyList<DiaryEntry>(), mealCandidates(rows, day, "snack", true))
    }

    @Test fun recentUsesLatestPortionAndCapsAtTwelve() {
        val items = (1L..16L).map { lunch.copy(id = it, name = "Food $it") }
        val last = items.last().copy(id = 17, amount = 200.0)
        val rows = items + last + lunch.copy(id = 18, meal = "water")
        assertEquals(listOf(last) + items.dropLast(1).takeLast(11).reversed(), mealCandidates(rows, day, "lunch", false))
    }
}
