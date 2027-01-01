package com.niamniam.kbjy

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.niamniam.kbjy.data.DiaryEntry
import com.niamniam.kbjy.diary.HistoryScreen
import com.niamniam.kbjy.profile.DailyGoal
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

// The keyboard can move the sheet between looking up Save and dispatching a touch.
internal fun SemanticsNodeInteractionsProvider.submitDiaryEdit(label: String) {
    onNode(hasText(label) and hasAnyAncestor(hasTestTag("diary-sheet")))
        .assertIsDisplayed()
        .assertIsEnabled()
        .performSemanticsAction(SemanticsActions.OnClick)
}

class HistoryScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun emptyDayHasOneGoalActionAndKeepsTheSelectedDate() {
        val day = LocalDate.of(2026, 12, 8)
        var opened = false
        var selected: LocalDate? = null
        compose.setContent {
            HistoryScreen(day, emptyList(), {}, {}, { selected = it }, {}, onSetGoals = { opened = true })
        }
        compose.onNodeWithText("Настроить цели").performClick()
        compose.onNodeWithText("Добавить за 8 декабря").performClick()
        compose.runOnIdle { assertEquals(true, opened); assertEquals(day, selected) }
    }

    @Test
    fun dayNavigationMovesOneDayInEachDirection() {
        val day = LocalDate.of(2026, 11, 22)
        val visited = mutableListOf<LocalDate>()
        compose.setContent {
            HistoryScreen(day, emptyList(), { visited.add(it) }, onDelete = {}, onAdd = {}, onUpdate = {})
        }
        compose.onNodeWithContentDescription("День назад").performClick()
        compose.onNodeWithContentDescription("День вперёд").performClick()
        compose.runOnIdle { assertEquals(listOf(day.minusDays(1), day.plusDays(1)), visited) }
    }

    @Test
    fun chartTracksSelectedDateAndChoosesEarlierDayOnTap() {
        val today = LocalDate.of(2026, 11, 29)
        val calories = mapOf(today to 90.5, today.minusDays(1) to 140.0)
        compose.setContent {
            var date by remember { mutableStateOf(today) }
            HistoryScreen(
                date, emptyList(), { date = it }, {}, {}, {},
                english = true,
                chartCalories = calories.filterKeys { !it.isAfter(date) },
            )
        }
        compose.onNodeWithContentDescription("Nov 29, 2026 · 90.5 kcal").assertIsSelected()
        compose.onNodeWithText("7 days ▾").assertDoesNotExist()
        compose.onNodeWithContentDescription("Nov 28, 2026 · 140 kcal").performClick()
        compose.onNodeWithContentDescription("Nov 28, 2026 · 140 kcal").assertIsSelected()
        compose.onNodeWithText("November 28, 2026").assertExists()
        compose.onNodeWithText("Nov 28, 2026 · 140 kcal").assertDoesNotExist()
        compose.onNodeWithText("140\u00A0kcal").assertExists()
        compose.onNodeWithContentDescription("Nov 29, 2026 · 90.5 kcal").assertDoesNotExist()
        compose.onNodeWithContentDescription("Next day").performClick()
        compose.onNodeWithContentDescription("Nov 29, 2026 · 90.5 kcal").assertIsSelected()
    }

    @Test
    fun historyPlansShowRemainingOverAndReachedWithDefaultWater() {
        val day = LocalDate.of(2026, 11, 29)
        val entry = DiaryEntry(id = 8, date = day.toString(), meal = "lunch", name = "Example",
            amount = 100.0, unit = "g", calories = 100.0, protein = 10.0,
            fat = 8.0, carbohydrate = 0.0, drinkMl = 100.0)
        compose.setContent {
            HistoryScreen(day, listOf(entry), {}, {}, {}, {},
                goal = DailyGoal(200.0, 10.0, 5.0, 0.0, null))
        }
        val list = compose.onNodeWithTag("history-list")
        list.performScrollToNode(hasText("Осталось 100\u00A0ккал"))
        compose.onNodeWithText("100 / 200\u00A0ккал").assertExists()
        list.performScrollToNode(hasText("Выше цели на 3\u00A0г"))
        compose.onNodeWithText("8 / 5\u00A0г").assertExists()
        list.performScrollToNode(hasText("0 / 0\u00A0г"))
        compose.onNodeWithText("0 / 0\u00A0г").assertExists()
        compose.onAllNodesWithText("Цель достигнута").assertCountEquals(2)
        list.performScrollToNode(hasText("Норма по умолчанию"))
        compose.onNodeWithText("100 / 2000\u00A0мл").assertExists()
        compose.onNodeWithText("Осталось 1900\u00A0мл").assertExists()
    }

    @Test
    fun caloriesPlanCanHaveUnconfiguredMacrosAndPersonalWater() {
        val day = LocalDate.of(2026, 11, 29)
        compose.setContent {
            HistoryScreen(day, emptyList(), {}, {}, {}, {},
                goal = DailyGoal(1950.0, 0.0, 0.0, 0.0, 1750.0, hasMacroGoals = false))
        }
        val list = compose.onNodeWithTag("history-list")
        list.performScrollToNode(hasText("Белки"))
        compose.onAllNodesWithText("Цель не задана").assertCountEquals(0)
        compose.onAllNodes(hasText("—") and !hasAnyAncestor(hasTestTag("history-calories-chart"))).assertCountEquals(0)
        list.performScrollToNode(hasText("0 / 1750\u00A0мл"))
        compose.onNodeWithText("Осталось 1750\u00A0мл").assertExists()
        compose.onNodeWithText("Норма по умолчанию").assertDoesNotExist()
    }

    @Test
    fun editorRoundsDisplayedProteinWithoutChangingUneditedNutrition() {
        val updated = AtomicReference<DiaryEntry>()
        val entry = DiaryEntry(id = 2, date = "2026-11-20", meal = "lunch", name = "Йогурт",
            amount = 415.0, unit = "г", calories = 292.16, protein = 12.035, fat = 8.3,
            carbohydrate = 42.33, drinkMl = 0.0)
        compose.setContent {
            HistoryScreen(LocalDate.parse(entry.date), listOf(entry), {}, {}, {}, { updated.set(it) })
        }
        compose.onNodeWithTag("history-list").performScrollToNode(hasText("Йогурт"))
        compose.onNodeWithContentDescription("Изменить").performScrollTo().performClick()
        compose.onNodeWithText("2,9").assertExists()
        val editedName = "Йогурт вишнёвый"
        compose.onNodeWithText("Название").performTextReplacement(editedName)
        compose.submitDiaryEdit("Сохранить")
        compose.waitUntil(10_000) { updated.get() != null }
        assertEquals(entry.copy(name = editedName), updated.get())
    }

    @Test
    fun waterEditorChangesVolumeAndPreservesLegacyWeightRatio() {
        val updated = AtomicReference<DiaryEntry>()
        val entry = DiaryEntry(id = 3, date = "2026-11-20", meal = "breakfast", name = "Вода",
            amount = 125.0, unit = "г", calories = 0.0, protein = 0.0,
            fat = 0.0, carbohydrate = 0.0, drinkMl = 250.123)
        compose.setContent {
            HistoryScreen(LocalDate.parse(entry.date), listOf(entry), {}, {}, {}, { updated.set(it) })
        }
        compose.onNodeWithTag("history-list").performScrollToNode(hasText("Вода · 250,12 мл"))
        val waterLabel = compose.onNodeWithText("Вода · 250,12 мл").fetchSemanticsNode().boundsInRoot
        val edit = compose.onNodeWithContentDescription("Изменить").fetchSemanticsNode().boundsInRoot
        val delete = compose.onNodeWithContentDescription("Удалить").fetchSemanticsNode().boundsInRoot
        assertTrue(edit.left >= waterLabel.center.x && delete.left >= edit.right)
        assertTrue(edit.top <= waterLabel.center.y && waterLabel.center.y <= edit.bottom)
        compose.onNodeWithContentDescription("Изменить").performScrollTo().performClick()
        compose.onNodeWithText("Объём воды, мл").assertExists()
        compose.onNodeWithText("Белки, г").assertDoesNotExist()
        compose.onNodeWithText("250,12").assertExists()
        compose.onNodeWithText("Сохранить").performClick()
        compose.waitUntil(10_000) { updated.get() != null }
        assertEquals(entry, updated.getAndSet(null))

        compose.onNodeWithContentDescription("Изменить").performScrollTo().performClick()
        compose.onNodeWithText("Объём воды, мл").performTextReplacement("0")
        compose.onNodeWithText("Сохранить").assertIsNotEnabled()
        compose.onNodeWithText("Объём воды, мл").performTextReplacement("500,246")
        compose.submitDiaryEdit("Сохранить")
        compose.waitUntil(10_000) { updated.get() != null }
        assertEquals(entry.copy(amount = 250.0, drinkMl = 500.246), updated.get())
    }

    @Test
    fun changingDrinkPortionRecalculatesNutritionAndVolume() {
        val updated = AtomicReference<DiaryEntry>()
        val entry = DiaryEntry(id = 1, date = "2026-11-20", meal = "lunch", name = "Сок",
            amount = 100.0, unit = "мл", calories = 40.0, protein = 0.0,
            fat = 0.0, carbohydrate = 10.0, drinkMl = 100.0)
        Log.i("HistoryScreenTest", "Mounting history screen")
        compose.setContent {
            HistoryScreen(
                date = LocalDate.parse(entry.date), entries = listOf(entry),
                onDateSelected = {}, onDelete = {}, onAdd = {}, onUpdate = { updated.set(it) },
            )
        }
        Log.i("HistoryScreenTest", "Opening edit dialog")
        compose.onNodeWithTag("history-list").performScrollToNode(hasText("40\u00A0ккал"))
        compose.onNodeWithText("40\u00A0ккал").assertExists()
        val macrosText = "Б 0,00 г · Ж 0,00 г · У 10,00 г"
        compose.onNodeWithTag("history-list").performScrollToNode(hasText(macrosText))
        val portion = compose.onNodeWithText("Обед · 100,00 мл · 40,00 ккал").assertIsDisplayed().getUnclippedBoundsInRoot()
        val macros = compose.onNodeWithText(macrosText).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(macros.top >= portion.bottom)
        compose.onNodeWithContentDescription("Изменить").performScrollTo().performClick()
        Log.i("HistoryScreenTest", "Replacing portion")
        compose.onNodeWithText("Количество (мл)").performTextReplacement("250")
        Log.i("HistoryScreenTest", "Saving edited entry")
        compose.submitDiaryEdit("Сохранить")
        compose.waitUntil(10_000) { updated.get() != null }
        val saved = checkNotNull(updated.get())
        assertEquals(100.0, saved.calories, 0.001)
        assertEquals(250.0, saved.drinkMl, 0.001)
        assertEquals(25.0, saved.carbohydrate, 0.001)
    }

    @Test
    fun trashIconOpensConfirmationBeforeDeletingEntry() {
        val deleted = AtomicReference<Long>()
        val entry = DiaryEntry(id = 7, date = "2026-11-20", meal = "lunch", name = "Сок",
            amount = 100.0, unit = "мл", calories = 40.0, protein = 0.0,
            fat = 0.0, carbohydrate = 10.0, drinkMl = 100.0)
        compose.setContent {
            HistoryScreen(LocalDate.parse(entry.date), listOf(entry), {}, { deleted.set(it) }, {}, {})
        }
        compose.onNodeWithTag("history-list").performScrollToNode(hasText("Сок"))
        compose.onNodeWithContentDescription("Удалить").performScrollTo().performClick()
        compose.onNodeWithText("Удалить запись?").assertExists()
        assertEquals(null, deleted.get())
        compose.onNode(hasText("Удалить") and hasAnyAncestor(hasTestTag("diary-sheet"))).performClick()
        compose.waitUntil(10_000) { deleted.get() == entry.id }
    }
}
