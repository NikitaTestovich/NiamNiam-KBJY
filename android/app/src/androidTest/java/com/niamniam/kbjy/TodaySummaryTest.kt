package com.niamniam.kbjy

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.niamniam.kbjy.profile.DailyGoal
import com.niamniam.kbjy.profile.AppTheme
import com.niamniam.kbjy.profile.NiamNiamTheme
import androidx.compose.runtime.mutableStateOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class TodaySummaryTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun allThemesShowTheSameReachedGoalWhenValuesRoundToTheSameAmount() {
        val theme = mutableStateOf(AppTheme.LIGHT)
        compose.setContent {
            NiamNiamTheme(theme.value) {
                TodaySummary(
                    DiaryItem(2000.001, 100.001, 65.0, 230.0, 600.0),
                    goal = DailyGoal(2000.0, 100.0, 65.0, 230.0, 2000.0),
                    english = false,
                )
            }
        }
        for (option in AppTheme.entries) {
            compose.runOnIdle { theme.value = option }
            compose.onAllNodesWithText("Цель достигнута").assertCountEquals(4)
            compose.onNodeWithText("Цель 2000\u00A0ккал").assertIsDisplayed()
            compose.onNodeWithText("100 / 100 г").assertIsDisplayed()
            compose.onNodeWithText("+0").assertDoesNotExist()
        }
    }

    @Test
    fun showsCaloriesAndMacrosBeforeGoalIsSet() {
        compose.setContent {
            MaterialTheme {
                TodaySummary(DiaryItem(820.0, 50.0, 30.0, 80.0, 0.0), goal = null, english = false)
            }
        }

        compose.onNodeWithTag("calorie-summary").assertIsDisplayed()
        compose.onNodeWithTag("macro-legend").assertIsDisplayed()
        compose.onNodeWithText("820").assertIsDisplayed()
        compose.onNodeWithText("ккал за день").assertIsDisplayed()
        compose.onNodeWithText("Цель не задана").assertIsDisplayed()
        for (amount in listOf("50 г", "30 г", "80 г")) {
            compose.onNodeWithText(amount).assertIsDisplayed()
        }
        compose.onNodeWithText("ккал осталось").assertDoesNotExist()
    }

    @Test
    fun emptyDayShowsZeroAndUnsetGoalInEnglish() {
        compose.setContent {
            MaterialTheme {
                TodaySummary(DiaryItem(0.0, 0.0, 0.0, 0.0, 0.0), goal = null, english = true)
            }
        }

        compose.onNodeWithTag("calorie-summary").assertIsDisplayed()
        compose.onNodeWithTag("macro-legend").assertIsDisplayed()
        compose.onNodeWithText("0").assertIsDisplayed()
        compose.onNodeWithText("kcal today").assertIsDisplayed()
        compose.onNodeWithText("No daily goal").assertIsDisplayed()
        compose.onNodeWithText("Carbohydrates").assertIsDisplayed()
    }

    @Test
    fun showsCalorieAndMacroOveragesInText() {
        compose.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    Box(Modifier.width(320.dp).testTag("compact-summary")) {
                        TodaySummary(
                            totals = DiaryItem(2220.0, 100.0, 75.0, 200.0, 0.0),
                            goal = DailyGoal(2100.0, 120.0, 70.0, 240.0, null),
                            english = false,
                        )
                    }
                }
            }
        }
        compose.onNodeWithTag("calories-consumed").assertTextEquals("2\u00A0220").assertIsDisplayed()
        compose.onNodeWithText("Цель 2100\u00A0ккал").assertIsDisplayed()
        compose.onNodeWithText("Выше цели на 120\u00A0ккал").assertIsDisplayed()
        compose.onNodeWithText("БЖУ относительно дневной цели").assertDoesNotExist()
        for (name in listOf("Белки", "Жиры", "Углеводы")) {
            compose.onNodeWithText(name).assertIsDisplayed()
        }
        for (amount in listOf("100 / 120 г", "75 / 70 г", "200 / 240 г")) {
            compose.onNodeWithText(amount).assertIsDisplayed()
        }
        compose.onNodeWithText("+5\u00A0г").assertIsDisplayed()
        compose.onNodeWithContentDescription("На 5 г выше цели").assertIsDisplayed()
    }

    @Test
    fun firstMealReplacesPlanWithProgress() {
        val empty = mutableStateOf(true)
        compose.setContent {
            MaterialTheme {
                TodaySummary(DiaryItem(if (empty.value) 0.0 else 200.0, 0.0, 0.0, 0.0, 250.0),
                    DailyGoal(2100.0, 100.0, 70.0, 250.0, 2000.0), false, emptyDay = empty.value)
            }
        }
        compose.onNodeWithText("100 г").assertExists()
        compose.onNodeWithText("Добавьте первый приём пищи").assertExists()
        compose.runOnIdle { empty.value = false }
        compose.onNodeWithText("Добавьте первый приём пищи").assertDoesNotExist()
        compose.onNodeWithText("0 / 100 г").assertExists()
    }
}
