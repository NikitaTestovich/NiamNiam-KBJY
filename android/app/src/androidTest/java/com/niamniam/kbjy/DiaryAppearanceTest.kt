package com.niamniam.kbjy

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.niamniam.kbjy.data.DiaryEntry
import com.niamniam.kbjy.profile.AppTheme
import com.niamniam.kbjy.profile.DailyGoal
import com.niamniam.kbjy.profile.NiamNiamTheme
import java.time.LocalDate
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class DiaryAppearanceTest {
    @get:Rule val compose = createComposeRule()

    // Opt-in previews use only the synthetic fixtures in this test, never a user's diary.
    private fun preview(index: Int, tag: String) {
        if (InstrumentationRegistry.getArguments().getString("saveDiaryPreviews") != "true") return
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bitmap = compose.onNodeWithTag(tag).performScrollTo().captureToImage().asAndroidBitmap()
        context.openFileOutput("preview-$index-$tag.png", 0).use {
            check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    @Test fun emptyAndFilledDaysInBothLanguagesAndEveryTheme() {
        val today = LocalDate.of(2026, 12, 13)
        val variant = mutableIntStateOf(0)
        val names = listOf("Омлет с помидорами, сладким перцем, зеленью и сливочным сыром",
            "Omelette with tomatoes, sweet peppers, herbs and cream cheese")
        compose.setContent {
            val i = variant.intValue
            val english = i % 4 >= 2
            val full = i % 2 == 1
            val name = names[i % 4 / 2]
            key(i) {
                NiamNiamTheme(AppTheme.entries[i / 4]) {
                    Surface {
                        Column(Modifier.width(340.dp).verticalScroll(rememberScrollState())) {
                            val totals = if (full) DiaryItem(1878.0, 108.75, 64.0, 216.75, 0.0)
                                else DiaryItem(0.0, 0.0, 0.0, 0.0, 0.0)
                            TodaySummary(totals, DailyGoal(2100.0, 100.0, 70.0, 250.0, 2000.0), english)
                            val meals = if (full) listOf(DiaryEntry(1, today.toString(), "breakfast", name,
                                600.0, "g", totals.calories, totals.protein, totals.fat, totals.carbohydrate)) else emptyList()
                            TodayLog(today.toString(), meals, 2000.0, english, {}, {}, {}, {}, {})
                            CaloriesChart(today, CaloriesPeriod(today.minusDays(6), today),
                                if (full) mapOf(today to totals.calories, today.minusDays(2) to 1400.0) else emptyMap(),
                                english, highlightedDate = today)
                        }
                    }
                }
            }
        }
        for (i in 0 until AppTheme.entries.size * 4) {
            compose.runOnIdle { variant.intValue = i }
            val english = i % 4 >= 2
            val full = i % 2 == 1
            val expected = if (!full) "0" else if (english) "1,878" else "1\u00A0878"
            compose.onNodeWithTag("calories-consumed").assertTextEquals(expected).assertIsDisplayed()
            preview(i, "calorie-summary")
            val meal = hasAnyAncestor(hasTestTag("today-meal-breakfast"))
            if (full) {
                compose.onNodeWithText(if (english) "+8.75\u00A0g" else "+8,75\u00A0г").assertIsDisplayed()
                compose.onNodeWithText(if (english) "222\u00A0kcal left" else "Осталось 222\u00A0ккал").assertIsDisplayed()
                compose.onNode(hasText(if (english) "Breakfast" else "Завтрак") and meal).performScrollTo().performClick()
                val food = compose.onNode(hasText(names[i % 4 / 2]) and meal).performScrollTo().assertIsDisplayed()
                val edit = compose.onNode(hasContentDescription(if (english) "Edit" else "Изменить") and meal)
                assertTrue(food.fetchSemanticsNode().boundsInRoot.right <= edit.fetchSemanticsNode().boundsInRoot.left)
            } else {
                compose.onNode(hasContentDescription(if (english) "Edit" else "Изменить") and meal).assertDoesNotExist()
            }
            preview(i, "today-meal-breakfast")
            compose.onNodeWithTag("history-calories-chart").performScrollTo().assertIsDisplayed()
            preview(i, "history-calories-chart")
            compose.onNode(isSelected() and hasAnyAncestor(hasTestTag("calorie-days"))).assertExists()
        }
    }
}
