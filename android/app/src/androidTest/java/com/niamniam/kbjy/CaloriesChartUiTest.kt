package com.niamniam.kbjy

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import com.niamniam.kbjy.profile.AppTheme
import com.niamniam.kbjy.profile.NiamNiamTheme
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test

class CaloriesChartUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun sixMonthChartCanReachTheLatestDayWithoutComposingAllBars() {
        val today = LocalDate.of(2026, 12, 13)
        val period = CaloriesPeriod(today.minusMonths(6), today)
        compose.setContent {
            NiamNiamTheme(AppTheme.LIGHT) {
                CaloriesChart(today, period, mapOf(today to 2150.0), true) {}
            }
        }
        compose.onNodeWithContentDescription("Dec 13, 2026 · 2150 kcal").assertDoesNotExist()
        compose.onNodeWithTag("calorie-days").performScrollToIndex(period.dates().lastIndex)
        compose.onNodeWithContentDescription("Dec 13, 2026 · 2150 kcal").performClick()
        compose.onNodeWithText("Dec 13, 2026 · 2150 kcal").assertExists()
    }

    @Test
    fun chartShowsUnitsOnlyWithSelectedValueAndLabelsMissingDays() {
        val today = LocalDate.of(2026, 11, 29)
        compose.setContent {
            NiamNiamTheme(AppTheme.LIGHT) {
                Box(Modifier.width(320.dp)) {
                    CaloriesChart(today, CaloriesPeriod.lastWeek(today), mapOf(today to 90.5), true) {}
                }
            }
        }
        compose.onNodeWithText("kcal", substring = true).assertDoesNotExist()
        compose.onNode(hasText("0") and hasAnyAncestor(hasTestTag("calorie-chart-scale"))).assertExists()
        compose.onNode(hasText("100") and hasAnyAncestor(hasTestTag("calorie-chart-scale"))).assertExists()
        compose.onNodeWithContentDescription("Nov 28, 2026 · No entries").performClick()
        compose.onNodeWithText("Nov 28, 2026 · No entries").assertExists()
        compose.onNodeWithContentDescription("Nov 29, 2026 · 90.5 kcal").performClick()
        compose.onNodeWithText("Nov 29, 2026 · 90.5 kcal").assertExists()
    }
}
