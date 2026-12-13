package com.niamniam.kbjy

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.niamniam.kbjy.data.DiaryDatabase
import com.niamniam.kbjy.data.DiaryEntry
import com.niamniam.kbjy.profile.AppLanguage
import com.niamniam.kbjy.profile.AppTheme
import com.niamniam.kbjy.profile.Profile
import com.niamniam.kbjy.profile.ProfileStore
import com.niamniam.kbjy.profile.Sex
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class WaterDiaryTest {
    @get:Rule val compose = createEmptyComposeRule()

    // IME animation can move the sheet between querying its bounds and injecting a touch.
    // Require a visible enabled action, invoke it once, and wait for the sheet to close.
    private fun submitSheet(label: String) {
        compose.onNodeWithText(label).assertIsEnabled().assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(8_000) { compose.onAllNodes(hasTestTag("diary-sheet")).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun waterFromHistoryUsesSelectedDayAndReturnsToIt() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("profile", 0)
        val previous = prefs.getString("state", null)
        val dao = DiaryDatabase.get(context).diaryDao()
        val day = LocalDate.now().minusDays(1).toString()
        val before = runBlocking { dao.entriesBetween(day, day).map { it.id }.toSet() }
        try {
            ProfileStore(context).save(Profile(Sex.MALE, 30, 180.0, 80.0, 1.2, AppLanguage.RUSSIAN, AppTheme.LIGHT), null)
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.onNodeWithTag("navigation-history").performClick()
                compose.onNodeWithContentDescription("День назад").performClick()
                compose.onNodeWithText("Добавить запись").performClick()
                compose.onNodeWithText("Добавить воду").performScrollTo().performClick()
                compose.onNodeWithText("Объём, мл").performTextReplacement("243,25")
                submitSheet("Записать воду")
                compose.waitUntil(8000) { compose.onAllNodes(hasTestTag("history-list")).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("history-list").performScrollToNode(hasText("Вода · 243,25 мл"))
                val entry = runBlocking { dao.entriesBetween(day, day).single { it.id !in before } }
                assertEquals("water", entry.meal)
                assertEquals(243.25, entry.drinkMl, 0.0)
            }
        } finally {
            runBlocking { dao.entriesBetween(day, day).filter { it.id !in before }.forEach { dao.delete(it.id) } }
            prefs.edit().putString("state", previous).commit()
        }
    }

    @Test
    fun quickWaterHasItsOwnSectionRegardlessOfSelectedMeal() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("profile", 0)
        val previous = prefs.getString("state", null)
        val dao = DiaryDatabase.get(context).diaryDao()
        val date = LocalDate.now().toString()
        val before = runBlocking { dao.entriesBetween(date, date).map { it.id }.toSet() }
        val caloriesBefore = runBlocking { dao.observeDailyCalories(date, date).first().singleOrNull()?.calories ?: 0.0 }
        val legacy = DiaryEntry(date = date, meal = "breakfast", name = "Вода", amount = 318.5, unit = "мл",
            calories = 0.0, protein = 0.0, fat = 0.0, carbohydrate = 0.0, drinkMl = 318.5)
        val (legacyId, teaId) = runBlocking {
            dao.insert(legacy) to dao.insert(legacy.copy(name = "Сок яблочный", amount = 192.0, drinkMl = 192.0, calories = 90.5))
        }
        try {
            ProfileStore(context).save(Profile(Sex.MALE, 30, 180.0, 80.0, 1.2, AppLanguage.RUSSIAN, AppTheme.LIGHT), null)
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.onNodeWithContentDescription("Добавить на завтрак").performScrollTo().performClick()
                compose.onNodeWithText("Назад").performClick()
                compose.onNodeWithTag("quick-add-water").performScrollTo().performClick()
                val panel = compose.onNodeWithTag("diary-sheet").fetchSemanticsNode().boundsInRoot
                val save = compose.onNodeWithText("Записать воду").fetchSemanticsNode().boundsInRoot
                assertTrue("Save spans the sheet instead of sharing a row with cancel", save.width >= panel.width * .75f)
                compose.onNodeWithText("250 мл").performClick()
                compose.onNodeWithText("250").assertExists()
                compose.onNodeWithText("Объём, мл").performTextReplacement("361,25")
                compose.onNodeWithText("361,25").assertExists()
                submitSheet("Записать воду")
                val newWater = hasText("361,25 мл") and hasAnyAncestor(hasTestTag("today-water"))
                compose.waitUntil(8_000) { compose.onAllNodes(newWater).fetchSemanticsNodes().isNotEmpty() }
                val saved = runBlocking { dao.entriesBetween(date, date).single { it.id !in before && it.id != legacyId && it.id != teaId } }
                assertEquals("water", saved.meal)
                assertEquals(361.25, saved.drinkMl, 0.0)
                val total = runBlocking { dao.observeDailyCalories(date, date).first().single() }
                assertEquals(caloriesBefore + 90.5, total.calories, 0.0)
                compose.onNode(newWater).performScrollTo().assertExists()
                compose.onNode(hasText("318,5 мл") and hasAnyAncestor(hasTestTag("today-water"))).assertExists()
                compose.onNode(hasText("Сок яблочный") and hasAnyAncestor(hasTestTag("today-water"))).assertDoesNotExist()
                compose.onNodeWithText("Сок яблочный").assertExists()
                val breakfast = hasAnyAncestor(hasTestTag("today-meal-breakfast"))
                compose.onNodeWithTag("today-meal-breakfast").performScrollTo()
                val title = compose.onNode(hasText("Завтрак") and breakfast).fetchSemanticsNode().boundsInRoot
                val calories = compose.onNode(hasText("90,5 ккал") and breakfast).fetchSemanticsNode().boundsInRoot
                val addFood = compose.onNode(hasContentDescription("Добавить на завтрак") and breakfast)
                    .fetchSemanticsNode().boundsInRoot
                assertTrue(calories.left > title.right)
                assertTrue(addFood.top > calories.bottom)
                assertTrue(addFood.center.x > title.center.x)
                compose.onNode(hasContentDescription("Удалить") and breakfast).assertExists()
                assertTrue(compose.onAllNodes(hasContentDescription("Удалить") and hasAnyAncestor(hasTestTag("today-water")))
                    .fetchSemanticsNodes().isNotEmpty())
                compose.onNode(hasContentDescription("Изменить") and breakfast).performScrollTo().performClick()
                compose.onNodeWithText("Количество (мл)").performTextReplacement("384")
                submitSheet("Сохранить")
                compose.waitUntil(8_000) { compose.onAllNodes(hasText("384 мл · 181 ккал")).fetchSemanticsNodes().isNotEmpty() }

                val waterActions = hasAnyAncestor(hasTestTag("today-water-entry-${saved.id}"))
                compose.onNode(hasContentDescription("Изменить") and waterActions).performScrollTo().performClick()
                compose.onNodeWithText("Объём воды, мл").performTextReplacement("410")
                submitSheet("Сохранить")
                compose.waitUntil(8_000) { compose.onAllNodes(hasText("410 мл") and waterActions).fetchSemanticsNodes().isNotEmpty() }
                val edited = runBlocking { dao.entriesBetween(date, date).associateBy { it.id } }
                assertEquals(181.0, checkNotNull(edited[teaId]).calories, 0.0)
                assertEquals(410.0, checkNotNull(edited[saved.id]).drinkMl, 0.0)
                compose.onNodeWithText("История").performClick()
                compose.onNodeWithTag("history-list").performScrollToNode(hasText("Вода · 410,00 мл"))
                compose.onNodeWithText("Вода · 410,00 мл").assertExists()
            }
            val preserved = runBlocking { dao.entriesBetween(date, date).single { it.id == legacyId } }
            assertEquals(legacy.copy(id = legacyId), preserved)
        } finally {
            runBlocking {
                dao.entriesBetween(date, date).filter { it.id !in before }.forEach { dao.delete(it.id) }
            }
            prefs.edit().putString("state", previous).commit()
        }
    }
}
