package com.niamniam.kbjy

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.niamniam.kbjy.profile.*
import com.niamniam.kbjy.data.DiaryDatabase
import com.niamniam.kbjy.data.DiaryEntry
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class PortionRestorationTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun starFromSearchOpensTheSamePortionAfterRecreation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("profile", 0)
        val original = prefs.getString("state", null)
        val db = DiaryDatabase.get(context)
        val title = "Шурпа с бараниной"
        val key = com.niamniam.kbjy.data.FavoriteKey("NIAMNIAM_REFERENCE_RECIPE", "shurpa-lamb")
        val dao = db.favoriteDao()
        val before = runBlocking { dao.observeKeys().first() }
        try {
            ProfileStore(context).save(Profile(Sex.MALE, 30, 175.0, 75.0, 1.2, AppLanguage.RUSSIAN, AppTheme.LIGHT), null)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.onNodeWithContentDescription("Добавить на обед").performScrollTo().performClick()
                compose.onNodeWithText("Поиск").performTextReplacement("шурпа")
                compose.waitUntil(15000) { compose.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithContentDescription("В избранное · $title").performClick()
                compose.waitUntil(10000) { runBlocking { key in dao.observeKeys().first() } }
                compose.onNodeWithText("Порций").assertDoesNotExist()
                compose.onNodeWithText("Поиск").performTextReplacement("")
                scenario.recreate()
                compose.waitUntil(15000) {
                    compose.onAllNodesWithText("Избранное", substring = true).fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithText("Избранное", substring = true).performClick()
                compose.onNodeWithText(title).performScrollTo().performClick()
                val count = compose.onNodeWithText("Порций").getUnclippedBoundsInRoot()
                val size = compose.onNodeWithText("Порция, г").getUnclippedBoundsInRoot()
                assertEquals(count.top, size.top)
                check(size.left >= count.right && size.right > size.left)
                compose.onNodeWithText("Добавить на обед").assertExists()
                compose.onNodeWithText("Добавить и продолжить").assertExists()
            }
        } finally {
            if (key !in before) runBlocking { dao.setPinned(key, false) }
            prefs.edit().putString("state", original).commit()
        }
    }

    @Test fun continueThenRepeatAndPickRecent() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("profile", 0)
        val original = prefs.getString("state", null)
        val today = LocalDate.now()
        val date = today.toString()
        val yesterday = today.minusDays(1).toString()
        val dao = DiaryDatabase.get(context).diaryDao()
        fun rows() = runBlocking { dao.entriesBetween(yesterday, date) }
        val originalFoods = runBlocking { dao.observeFoods().first().map { it.id }.toSet() }
        val before = rows().map { it.id }.toSet()
        val sample = DiaryEntry(date = yesterday, meal = "lunch", name = "Суп из тыквы", amount = 250.0,
            unit = "г", calories = 123.0, protein = 4.0, fat = 5.0, carbohydrate = 15.0)
        fun added() = rows().filter { it.date == date && it.id !in before }
        try {
            runBlocking { dao.insert(sample) }
            ProfileStore(context).save(Profile(Sex.MALE, 30, 175.0, 75.0, 1.2, AppLanguage.RUSSIAN, AppTheme.LIGHT), null)
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.onNodeWithContentDescription("Добавить на обед").performScrollTo().performClick()
                compose.onNodeWithText("Поиск").performTextReplacement("Рис белый варёный")
                compose.waitUntil(15000) { compose.onAllNodesWithText("Рис белый варёный", substring = true).fetchSemanticsNodes().size > 1 }
                compose.onAllNodesWithText("Рис белый варёный без добавленного жира", substring = true)[0].performClick()
                compose.waitForIdle()
                compose.onNodeWithText("Добавить и продолжить").performClick()
                compose.waitUntil(10000) { added().isNotEmpty() }
                compose.waitUntil(10000) { compose.onAllNodesWithText("Добавлено:", substring = true).fetchSemanticsNodes().isNotEmpty() }
                assertEquals(1, added().size)
                compose.onNodeWithText("Поиск").performTextReplacement("Рис белый варёный")
                compose.onNodeWithText("Рис белый варёный без добавленного жира").assertExists()
                compose.onNodeWithText("Поиск").performTextReplacement("")
                compose.onNodeWithText("Повторить приём").performClick()
                compose.waitUntil(10000) { compose.onAllNodesWithText("Добавить (1) · 123 ккал").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("Добавить (1) · 123 ккал").performClick()
                compose.waitUntil(10000) { added().size == 2 }
                assertEquals(sample.copy(date = date), added().last().copy(id = 0))
                compose.onNodeWithContentDescription("Добавить на ужин").performScrollTo().performClick()
                compose.onNodeWithText("Недавние").performClick()
                compose.waitUntil(10000) { compose.onAllNodesWithText(sample.name).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText(sample.name).performClick()
                compose.onNodeWithText("Добавить (1) · 123 ккал").performClick()
                compose.waitUntil(10000) { added().size == 3 }
                assertEquals(sample.copy(date = date, meal = "dinner"), added().last().copy(id = 0))
            }
        } finally {
            val created = rows().filter { it.id !in before }
            runBlocking {
                created.forEach { dao.delete(it.id) }
                dao.observeFoods().first().filter { it.id !in originalFoods && it.sourceRecordId == "2708408" }
                    .forEach { dao.deletePersonalFoodRow(it.id) }
            }
            prefs.edit().putString("state", original).commit()
        }
    }

    @Test fun unfinishedCatalogPortionSurvivesRecreation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("profile", 0)
        val original = prefs.getString("state", null)
        ProfileStore(context).save(Profile(Sex.MALE, 30, 175.0, 75.0, 1.2, AppLanguage.RUSSIAN, AppTheme.LIGHT), null)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.onNodeWithContentDescription("Добавить на обед").performScrollTo().performClick()
                val heights = listOf("Создать", "Сканировать", "Рецепт").map {
                    compose.onNodeWithText(it).getUnclippedBoundsInRoot().let { bounds -> bounds.bottom - bounds.top }
                }
                assertEquals(1, heights.distinct().size)
                compose.capturePreview("pick")
                compose.onNodeWithText("Поиск").performTextReplacement("яблок")
                compose.waitUntil(10_000) {
                    compose.onAllNodesWithText("Яблоко сырое").fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithText("Яблоко сырое").performClick()
                compose.onNodeWithText("Порций").performTextReplacement("1")
                compose.onNodeWithText("Порция, г").performTextReplacement("250")
                compose.onNodeWithText("152,5 ккал").assertExists()
                compose.onNodeWithText("Добавить на обед").assertExists()
                compose.onNodeWithText("Отмена").performScrollTo().performClick()
                compose.onNodeWithText("Поиск", substring = false).performTextReplacement("Рис белый варёный")
                compose.waitUntil(10_000) { compose.onAllNodesWithText("Рис белый варёный", substring = true).fetchSemanticsNodes().size > 1 }
                compose.onNodeWithText("Рис белый варёный без добавленного жира", substring = true).performClick()
                compose.onNodeWithText("Порций").performTextReplacement("0")
                compose.onNodeWithText("Введите число больше нуля.").assertExists()
                compose.onNodeWithText("Порций").performTextReplacement("1")
                compose.onNodeWithText("Учесть как напиток").performScrollTo().performClick()
                compose.onNodeWithText("Общий объём, мл").assertExists()
                compose.onNodeWithText("Учесть как напиток").performClick()
                compose.onNodeWithText("Общий объём, мл").assertDoesNotExist()
                compose.onNodeWithText("Порция, г", substring = true).performTextReplacement("250")
                compose.onNodeWithText("Порций").performTextReplacement("2")
                compose.capturePreview("portion")
                scenario.recreate()
                compose.onNodeWithText("Порция, г", substring = true).assertExists()
                compose.onNodeWithText("250").assertExists()
                compose.onNodeWithText("2").assertExists()
                compose.onNodeWithText("Добавить на обед").assertExists()
            }
        } finally {
            prefs.edit().putString("state", original).commit()
        }
    }
}
