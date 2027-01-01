package com.niamniam.kbjy

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performTextReplacement
import com.niamniam.kbjy.profile.AppLanguage
import com.niamniam.kbjy.profile.WeightDao
import com.niamniam.kbjy.profile.WeightMeasurement
import com.niamniam.kbjy.profile.WeightScreen
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class WeightScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun tenMeasurementsKeepGapsAndShowPeriodChange() {
        val first = LocalDate.now().minusDays(12)
        val offsets = listOf(0, 1, 3, 5, 7, 8, 9, 10, 11, 12)
        val weights = listOf(72.51, 73.05, 73.10, 72.70, 72.02, 72.55, 71.68, 72.61, 71.34, 71.97)
        val rows = offsets.mapIndexed { i, day ->
            WeightMeasurement(i + 1L, first.plusDays(day.toLong()).toString(), weights[i])
        }
        val dao = TestWeightDao(*rows.toTypedArray())
        compose.setContent { WeightScreen(dao, AppLanguage.RUSSIAN, onBack = {}) }
        compose.onNodeWithText("Всё").performClick()
        compose.onNodeWithTag("latest-weight").assertTextEquals("71,97 кг")
        compose.onNodeWithText("-0,54 кг за период").assertIsDisplayed()
        compose.onNodeWithText("72,5").assertIsDisplayed()
        compose.onNodeWithText("73,5").assertIsDisplayed()
        val label = java.time.format.DateTimeFormatter.ofPattern("d.MM")
        compose.onNodeWithTag("weight-axis-middle").assertTextEquals(first.plusDays(6).format(label))
        compose.onNodeWithText(first.plusDays(3).format(label)).assertIsDisplayed()
        compose.onNodeWithText(first.plusDays(9).format(label)).assertIsDisplayed()
        compose.capturePreview("ten-weights")
    }

    @Test fun chartAnnouncesNetChangeForTheSelectedDates() {
        val today = LocalDate.now()
        val dao = TestWeightDao(WeightMeasurement(1, today.minusDays(1).toString(), 75.0),
            WeightMeasurement(2, today.toString(), 74.25))
        val language = androidx.compose.runtime.mutableStateOf(AppLanguage.RUSSIAN)
        compose.setContent { WeightScreen(dao, language.value, onBack = {}) }
        compose.onNodeWithText("Всё").performClick()
        compose.onNodeWithContentDescription("вес снизился на 0,75 кг", substring = true).assertExists()
        compose.onNodeWithTag("weight-date-range").assertExists()
        compose.onNodeWithText("-0,75 кг за период").assertExists()
        compose.runOnIdle { language.value = AppLanguage.ENGLISH }
        compose.onNodeWithContentDescription("weight decreased by 0.75 kg", substring = true).assertExists()
        dao.measurements.update { rows -> rows.map { if (it.id == 2L) it.copy(kilograms = 76.5) else it } }
        compose.onNodeWithContentDescription("weight increased by 1.5 kg", substring = true).assertExists()
        dao.measurements.update { rows -> rows.map { it.copy(kilograms = 75.0) } }
        compose.onNodeWithContentDescription("weight unchanged", substring = true).assertExists()
    }

    @Test fun opensTheWeightFormOnlyWhenRequestedAndRecordsTheMeasurement() {
        val dao = TestWeightDao()
        compose.setContent { WeightScreen(dao, AppLanguage.RUSSIAN, onBack = {}) }

        compose.onNodeWithText("Дата замера", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Вес, кг").assertDoesNotExist()
        compose.onNodeWithText("Записать вес").performScrollTo().performClick()
        compose.onNodeWithText("Дата замера", substring = true).assertIsDisplayed()
        fun submitWeight(value: String) {
            compose.onNodeWithText("Вес, кг").performTextReplacement(value)
            // The IME can move the sheet between locating Save and delivering a touch.
            compose.onNodeWithText("Сохранить").assertIsEnabled().assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.OnClick)
        }
        submitWeight("0")
        compose.onNodeWithText("Введите вес больше нуля.").assertExists()
        assertEquals(0, dao.measurements.value.size)
        submitWeight("72,56")

        compose.waitUntil(5_000) { dao.measurements.value.size == 1 }
        compose.onNodeWithText("Для сравнения нужен замер за другой день.").assertExists()
        compose.onNodeWithTag("latest-weight").performScrollTo().assertIsDisplayed().assertTextEquals("72,56 кг")
        compose.onNodeWithText("Вес, кг").assertDoesNotExist()
        assertEquals(LocalDate.now().toString(), dao.measurements.value.single().date)
    }

    @Test fun editsAndDeletesFromTheHistoryRowWithoutRoundingAnUnchangedWeight() {
        val date = LocalDate.now().toString()
        val initial = WeightMeasurement(1, date, 74.1234)
        val dao = TestWeightDao(initial)
        compose.setContent { WeightScreen(dao, AppLanguage.RUSSIAN, onBack = {}) }

        compose.onNodeWithText(formatDiaryDate(LocalDate.parse(date), english = false)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Изменить вес").performScrollTo().performClick()
        compose.onNodeWithText("74,12").assertIsDisplayed()
        compose.onNodeWithText("Сохранить").performClick()
        compose.waitUntil(5_000) { dao.updated.value != null }
        assertEquals(initial, dao.updated.value)

        compose.onNodeWithContentDescription("Удалить замер веса").performScrollTo().performClick()
        compose.onNodeWithText("Удалить").performClick()
        compose.waitUntil(5_000) { dao.measurements.value.isEmpty() }
        compose.onNodeWithText("74,12 кг").assertDoesNotExist()
    }

    @Test fun allTimeHistoryScrollsToOldestMeasurement() {
        val today = LocalDate.now()
        val rows = List(365) { WeightMeasurement(it + 1L, today.minusDays(it.toLong()).toString(), 75.0) }
        val dao = TestWeightDao(*rows.toTypedArray())
        compose.setContent { WeightScreen(dao, AppLanguage.RUSSIAN, onBack = {}) }
        compose.onNodeWithText("Всё").performClick()
        compose.onNodeWithTag("weight-axis-middle").assertExists()
        val firstDay = formatDiaryDate(today.minusDays(364), english = false)
        compose.onNodeWithText(firstDay).assertDoesNotExist()
        compose.onNodeWithTag("weight-list").performScrollToNode(hasText(firstDay))
        compose.onNodeWithText(firstDay).assertIsDisplayed()
    }

    private class TestWeightDao(vararg initial: WeightMeasurement) : WeightDao {
        val measurements = MutableStateFlow(initial.toList())
        val updated = MutableStateFlow<WeightMeasurement?>(null)

        override fun observeAll() = measurements

        override suspend fun insert(measurement: WeightMeasurement) {
            measurements.update { it + measurement.copy(id = 1) }
        }

        override suspend fun update(measurement: WeightMeasurement) {
            measurements.update { rows -> rows.map { if (it.id == measurement.id) measurement else it } }
            updated.value = measurement
        }

        override suspend fun delete(id: Long) {
            measurements.update { rows -> rows.filterNot { it.id == id } }
        }
    }
}
