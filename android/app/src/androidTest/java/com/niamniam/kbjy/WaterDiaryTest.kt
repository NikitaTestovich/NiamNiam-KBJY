package com.niamniam.kbjy

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.assertTextEquals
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
import com.niamniam.kbjy.reports.DailyReports
import com.niamniam.kbjy.reports.XlsxExporter
import com.niamniam.kbjy.reports.ReportSheet
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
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
                compose.onNodeWithText("Настроить цели").performClick()
                compose.onNodeWithText("Дневные цели").assertExists()
                compose.onNodeWithText("Назад").performClick()
                compose.onNodeWithTag("navigation-history").performClick()
                compose.onNodeWithContentDescription("День назад").performClick()
                compose.onNodeWithText("Добавить за ", substring = true).performClick()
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
            dao.insert(legacy) to dao.insert(legacy.copy(name = "Сок яблочный", amount = 192.0, drinkMl = 192.0, calories = 90.5,
                protein = 2.0, fat = 1.0, carbohydrate = 18.0))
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
                compose.onNodeWithText("Объём, мл").performTextReplacement("0")
                compose.onNodeWithText("Введите объём больше нуля.").assertExists()
                compose.onNodeWithText("250 мл").performClick()
                compose.onNodeWithText("250").assertExists()
                compose.onNodeWithText("Объём, мл").performTextReplacement("361,25")
                compose.onNodeWithText("361,25").assertExists()
                submitSheet("Записать воду")
                compose.onNodeWithTag("fluid-details").performScrollTo().performClick()
                val newWater = hasText("361,25 мл") and hasAnyAncestor(hasTestTag("today-water"))
                compose.waitUntil(8_000) { compose.onAllNodes(newWater).fetchSemanticsNodes().isNotEmpty() }
                val saved = runBlocking { dao.entriesBetween(date, date).single { it.id !in before && it.id != legacyId && it.id != teaId } }
                assertEquals("water", saved.meal)
                assertEquals(361.25, saved.drinkMl, 0.0)
                val total = runBlocking { dao.observeDailyCalories(date, date).first().single() }
                assertEquals(caloriesBefore + 90.5, total.calories, 0.0)
                compose.onNode(newWater).performScrollTo().assertExists()
                compose.onNode(hasText("318,5 мл") and hasAnyAncestor(hasTestTag("today-water"))).assertExists()
                compose.onNode(hasText("Сок яблочный") and hasAnyAncestor(hasTestTag("today-water"))).assertExists()

                val breakfast = hasAnyAncestor(hasTestTag("today-meal-breakfast"))
                compose.onNodeWithTag("today-meal-breakfast").performScrollTo()
                val title = compose.onNode(hasText("Завтрак") and breakfast, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                val calories = compose.onNode(hasText("90,5 ккал") and breakfast, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                val addFood = compose.onNode(hasContentDescription("Добавить на завтрак") and breakfast)
                    .fetchSemanticsNode().boundsInRoot
                assertTrue(calories.left > title.right)
                assertTrue(addFood.left >= calories.right)
                assertTrue(addFood.center.x > title.center.x)
                compose.onNode(hasText("Сок яблочный") and breakfast).assertDoesNotExist()
                compose.onNode(hasText("Завтрак") and breakfast).performClick()
                compose.onNode(hasText("Сок яблочный") and breakfast).assertExists()
                compose.onNode(hasContentDescription("Удалить") and breakfast).assertExists()
                assertTrue(compose.onAllNodes(hasContentDescription("Удалить") and hasAnyAncestor(hasTestTag("today-water")))
                    .fetchSemanticsNodes().isNotEmpty())
                compose.onNode(hasContentDescription("Изменить") and breakfast).performScrollTo().performClick()
                compose.onNodeWithText("Количество (мл)").performTextReplacement("384")
                submitSheet("Сохранить")
                compose.waitUntil(8_000) { compose.onAllNodes(hasText("384 мл · 181 ккал")).fetchSemanticsNodes().isNotEmpty() }

                val juiceActions = hasAnyAncestor(hasTestTag("today-water-entry-$teaId"))
                compose.onNode(hasContentDescription("Изменить") and juiceActions).performScrollTo().performClick()
                compose.onNodeWithText("Количество (мл)").performTextReplacement("288")
                submitSheet("Сохранить")
                compose.waitUntil(8_000) {
                    compose.onAllNodes(hasText("288 мл · 135,75 ккал") and breakfast).fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNode(hasText("288 мл · Завтрак") and juiceActions).assertExists()
                val waterActions = hasAnyAncestor(hasTestTag("today-water-entry-${saved.id}"))
                compose.onNode(hasContentDescription("Изменить") and waterActions).performScrollTo().performClick()
                compose.onNodeWithText("Объём воды, мл").performTextReplacement("410")
                submitSheet("Сохранить")
                compose.waitUntil(8_000) { compose.onAllNodes(hasText("410 мл") and waterActions).fetchSemanticsNodes().isNotEmpty() }
                val edited = runBlocking { dao.entriesBetween(date, date).associateBy { it.id } }
                assertEquals(135.75, checkNotNull(edited[teaId]).calories, 0.0)
                assertEquals(410.0, checkNotNull(edited[saved.id]).drinkMl, 0.0)
                compose.onNodeWithTag("calories-consumed").assertTextEquals("135,75")
                compose.onNodeWithText("1016,5 / 2000 мл").assertExists()
                for (value in listOf("3 г", "1,5 г", "27 г")) compose.onNodeWithText(value).assertExists()
                verifyDrinkExport(LocalDate.parse(date), edited.filterKeys { it !in before }.values.toList())
                compose.onNodeWithText("История").performClick()
                for (value in listOf("135,75\u00A0ккал", "3\u00A0г", "1,5\u00A0г", "27\u00A0г", "1016,5 / 2000\u00A0мл")) {
                    compose.onNodeWithTag("history-list").performScrollToNode(hasText(value))
                }
                compose.onNodeWithTag("history-list").performScrollToNode(hasTestTag("history-water-toggle"))
                compose.onNodeWithTag("history-water-toggle").performClick()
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

    private fun verifyDrinkExport(day: LocalDate, rows: List<DiaryEntry>) {
        val output = ByteArrayOutputStream()
        XlsxExporter.write(DailyReports.create(day, day, rows), output, sheets = setOf(ReportSheet.DAYS, ReportSheet.DIARY))
        val sheets = mutableMapOf<String, Map<String, String>>()
        ZipInputStream(output.toByteArray().inputStream()).use { zip ->
            while (true) {
                val path = zip.nextEntry?.name ?: break
                if (!path.startsWith("xl/worksheets/")) continue
                val xml = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(zip.readBytes().inputStream())
                val cells = xml.getElementsByTagName("c")
                sheets[path.substringAfterLast('/')] = (0 until cells.length).associate { index ->
                    val cell = cells.item(index)
                    cell.attributes.getNamedItem("r").nodeValue to cell.textContent
                }
            }
        }
        val daily = sheets.getValue("sheet1.xml")
        val diary = sheets.getValue("sheet2.xml")
        assertEquals(3, diary.keys.count { it.startsWith("C") && it != "C1" })
        assertEquals(1, diary.values.count { it == "Сок яблочный" })
        listOf(135.75, 3.0, 1.5, 27.0, 1016.5).forEachIndexed { index, expected ->
            assertEquals(expected, daily.getValue("BDFHJ"[index] + "2").toDouble(), 0.0001)
            val sum = (2..4).sumOf { diary.getValue("FGHIJ"[index] + it.toString()).toDouble() }
            assertEquals(expected, sum, 0.0001)
        }
    }
}
