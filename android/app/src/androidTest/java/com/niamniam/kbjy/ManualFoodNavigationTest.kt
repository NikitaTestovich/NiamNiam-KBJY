package com.niamniam.kbjy

import android.app.Instrumentation
import android.app.Activity
import java.io.File
import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.MediaStore
import android.view.WindowManager.LayoutParams
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.niamniam.kbjy.profile.*
import com.niamniam.kbjy.data.DiaryDatabase
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.lifecycle.Lifecycle
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

internal fun ComposeTestRule.openLabelCapture(option: String) {
    closeSoftKeyboard()
    val readLabel = onNodeWithText("Считать этикетку")
    waitUntil(15_000) { readLabel.performScrollTo().isDisplayed() }
    readLabel.assertIsDisplayed().performClick()
    waitUntil(15_000) { onAllNodes(hasText(option)).fetchSemanticsNodes().isNotEmpty() }
    val button = onNodeWithText(option)
    if (option == "Выбрать фото") button.performScrollTo()
    button.assertIsDisplayed().performClick()
}

class ManualFoodNavigationTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val fields = listOf("Название", "Калории, ккал", "Белки, г", "Жиры, г", "Углеводы, г", "Порция, г")

    private fun assertFreshForm(name: String = "", catalogOnly: Boolean = false) {
        val labels = if (catalogOnly) fields.dropLast(1) + "Обычная порция, г" else fields
        labels.forEachIndexed { index, label ->
            val field = compose.onNodeWithText(label).performScrollTo().fetchSemanticsNode()
            val expected = when {
                index == 0 -> name
                index == 5 && catalogOnly -> "100"
                else -> ""
            }
            assertEquals(label, expected, field.config[SemanticsProperties.EditableText].text)
        }
        compose.onNodeWithText("г").assertIsSelected()
        compose.onNodeWithText("Учесть как напиток").assertDoesNotExist()
    }

    private fun fillForm(vararg values: String) {
        fields.zip(values.toList()).forEach { (label, value) ->
            compose.onNodeWithText(label).performScrollTo().performTextReplacement(value)
        }
    }

    private fun withDiary(test: (ActivityScenario<MainActivity>, com.niamniam.kbjy.data.DiaryDao) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("profile", 0)
        val original = prefs.getString("state", null)
        val database = DiaryDatabase.get(context)
        val dao = database.diaryDao()
        val day = LocalDate.now().toString()
        val rows = runBlocking { dao.entriesBetween(day, day).map { it.id }.toSet() }
        val cards = runBlocking { dao.observeFoods().first().map { it.id }.toSet() }
        try {
            ProfileStore(context).save(Profile(Sex.MALE, 30, 175.0, 75.0, 1.2, AppLanguage.RUSSIAN, AppTheme.LIGHT), null)
            ActivityScenario.launch(MainActivity::class.java).use { test(it, dao) }
        } finally {
            prefs.edit().putString("state", original).commit()
            runBlocking {
                dao.entriesBetween(day, day).filter { it.id !in rows && it.name in setOf("DEMO A", "DEMO B") }
                    .forEach { dao.delete(it.id) }
                dao.observeFoods().first().filter { it.id !in cards && it.name in setOf("DEMO A", "DEMO B") }
                    .forEach { database.deletePersonalFood(it.id) }
            }
        }
    }

    @Suppress("DEPRECATION")
    @Test fun editingCarbohydratesKeepsNavigationAndSaveVisible() = withDiary { scenario, _ ->
        compose.onNodeWithContentDescription("Добавить на обед").performScrollTo().performClick()
        compose.onNodeWithText("Создать").performClick()
        val carbs = compose.onNodeWithText("Углеводы, г")
        carbs.performScrollTo().performClick().performTextInput("12")
        // A hardware keyboard on CI can mask the whole-window pan seen with the soft keyboard.
        scenario.onActivity { activity ->
            assertEquals(LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
                activity.window.attributes.softInputMode and LayoutParams.SOFT_INPUT_MASK_ADJUST)
        }
        carbs.assertIsFocused().assertIsDisplayed()
        compose.onNodeWithText("Назад").assertIsDisplayed()
        compose.onNodeWithText("Сохранить").assertIsDisplayed()
    }

    @Test fun nextProductAfterGalleryScanHasNoPreviousLabelOrValues() = withDiary { scenario, dao ->
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val camera = File(context.cacheDir, "camera").apply { mkdirs() }
        val original = File.createTempFile("gallery-source-", ".png", camera)
        val capture = File(camera, "capture.jpg")
        val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", original)
        val picker = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != MediaStore.ACTION_PICK_IMAGES && intent.action != Intent.ACTION_OPEN_DOCUMENT) return null
                return Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(uri))
            }
        }
        fun createFood() {
            compose.waitUntil(15_000) {
                compose.onAllNodes(hasContentDescription("Добавить на обед")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription("Добавить на обед").performScrollTo().performClick()
            compose.onNodeWithText("Создать").performClick()
        }
        fun awaitText(text: String) = compose.waitUntil(45_000) {
            compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
        }
        instrumentation.addMonitor(picker)
        try {
            val bytes = instrumentation.context.assets.open("ocr/nutrition-drink-ru.png").use { it.readBytes() }
            original.writeBytes(bytes)
            createFood()
            compose.onNodeWithText("Название").performTextInput("DEMO A")
            compose.openLabelCapture("Выбрать фото")
            awaitText("Распознать")
            scenario.recreate()
            awaitText("Распознать")
            check(capture.readBytes().contentEquals(bytes))
            compose.onNodeWithText("Распознать").performClick()
            awaitText("Изменить область")
            compose.onNodeWithText("мл").assertIsSelected()
            compose.onNodeWithText("Порция, мл").performScrollTo().performTextReplacement("200")
            compose.onNodeWithText("Сохранить").performClick()
            createFood()
            assertFreshForm()
            compose.onNodeWithText("Изменить область").assertDoesNotExist()
            compose.onNodeWithText("Распознано").assertDoesNotExist()
            check(!capture.exists())
            check(original.readBytes().contentEquals(bytes))
            val day = LocalDate.now().toString()
            val saved = runBlocking { dao.entriesBetween(day, day).last { it.name == "DEMO A" } }
            assertEquals(90.0, saved.calories, 0.0)
        } finally {
            instrumentation.removeMonitor(picker)
            original.delete()
        }
    }

    @Test fun secondCreateStartsEmpty() = withDiary { scenario, dao ->
        val day = LocalDate.now().toString()
        fun addToLunch() {
            compose.waitUntil(10000) { compose.onAllNodes(hasContentDescription("Добавить на обед")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("Добавить на обед").performScrollTo().performClick()
            compose.onNodeWithText("Создать").performClick()
        }
        addToLunch()
        fillForm("DEMO A", "173", "11", "5", "21", "125")
        scenario.moveToState(Lifecycle.State.CREATED)
        scenario.moveToState(Lifecycle.State.RESUMED)
        scenario.recreate()
        compose.onNodeWithText("DEMO A").assertExists()
        compose.onNodeWithText("125").assertExists()
        compose.onNodeWithText("Сохранить").performClick()
        addToLunch()
        val first = runBlocking { dao.entriesBetween(day, day).last { it.name == "DEMO A" } }
        assertEquals(216.25, first.calories, 0.0)
        assertFreshForm()
        fillForm("DEMO B", "120", "8", "4", "13", "50")
        compose.onNodeWithText("Сохранить").performClick()
        compose.waitUntil(10000) { compose.onAllNodes(hasContentDescription("Добавить на ужин")).fetchSemanticsNodes().isNotEmpty() }
        val both = runBlocking { dao.entriesBetween(day, day).takeLast(2) }
        assertEquals(first, both.first())
        assertEquals("DEMO B", both.last().name)
        assertEquals("lunch", both.last().meal)
        assertEquals(60.0, both.last().calories, 0.0)
        compose.onNodeWithContentDescription("Добавить на ужин").performScrollTo().performClick()
        compose.onNodeWithText("Создать").performClick()
        assertFreshForm()
    }

    @Test fun emptySearchCarriesOnlyNewName() = withDiary { _, _ ->
        compose.onNodeWithContentDescription("Добавить на обед").performScrollTo().performClick()
        compose.onNodeWithText("Создать").performClick()
        fillForm("DEMO A", "173", "11", "5", "21", "125")
        compose.onNodeWithText("мл").performScrollTo().performClick()
        compose.onNodeWithText("Сохранить").performClick()
        compose.waitUntil(10000) { compose.onAllNodes(hasText("История")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("История").performClick()
        compose.onNodeWithText("Добавить запись").performClick()
        compose.onNodeWithText("Ужин").performClick()
        val next = "DEMO B новый продукт"
        compose.onNodeWithText("Поиск").performTextReplacement(next)
        compose.onNodeWithText("Создать продукт").performClick()
        assertFreshForm(next)
        compose.onNodeWithText("Назад").performClick()
        compose.onNodeWithText("Назад").performClick()
        compose.onNodeWithText("Назад").performClick()
        compose.onNodeWithTag("navigation-today").performClick()
        compose.onNodeWithText("Мои блюда").performScrollTo().performClick()
        compose.onNodeWithText("Создать").performClick()
        assertFreshForm(catalogOnly = true)
    }

    @Test
    fun formSurvivesUnavailableCameraAndIsClearedAfterCancelAndSave() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val cameraUnavailable = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action == MediaStore.ACTION_IMAGE_CAPTURE) throw ActivityNotFoundException("Test camera unavailable")
                return null
            }
        }
        val prefs = context.getSharedPreferences("profile", 0)
        val original = prefs.getString("state", null)
        ProfileStore(context).save(
            Profile(Sex.MALE, 30, 175.0, 75.0, 1.2, AppLanguage.RUSSIAN, AppTheme.LIGHT),
            DailyGoal(2000.0, 100.0, 70.0, 200.0, null),
        )
        instrumentation.addMonitor(cameraUnavailable)
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.onNodeWithContentDescription("Добавить на обед").performScrollTo().performClick()
                compose.waitUntil(10_000) {
                    compose.onAllNodes(hasText("Базовые продукты")).fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithText("Поиск").performTextReplacement("zzzznomatch")
                compose.onNodeWithText("Ничего не найдено").assertExists()
                compose.onNodeWithText("Создать продукт").performClick()
                compose.onNodeWithText("zzzznomatch").assertExists()
                compose.onNodeWithText("Назад").performClick()
                compose.onNodeWithText("Поиск").performTextReplacement("")
                compose.onNodeWithText("Готовые блюда").performClick()
                val catalog = compose.onNode(hasScrollAction())
                catalog.performScrollToNode(hasText("Бефстроганов из говядины", substring = true))
                compose.onNodeWithText("Бефстроганов из говядины", substring = true).assertExists()
                catalog.performScrollToIndex(0)
                compose.onNodeWithText("Готовые блюда").performClick()
                compose.onNodeWithText("Создать").performClick()
                compose.onNodeWithText("Название").performTextInput("Рыба тест")
                compose.onNodeWithText("Порция, г").performScrollTo().performTextInput("250")
                compose.openLabelCapture("Открыть камеру")
                compose.onNodeWithText("Приложение камеры недоступно. Введите данные вручную.").assertExists()
                compose.onNodeWithText("Ввести вручную").performClick()
                compose.onNodeWithText("Рыба тест").assertExists()
                compose.onNodeWithText("250").assertExists()
                compose.onNodeWithText("Назад").performClick()
                compose.onNodeWithText("Продолжить ввод").performClick()
                compose.onNodeWithText("Рыба тест").assertExists()
                compose.onNodeWithText("Назад").performClick()
                compose.onNodeWithText("Выйти без сохранения").performClick()
                compose.onNodeWithText("Создать").performClick()
                compose.onNodeWithText("Рыба тест").assertDoesNotExist()
                compose.onNodeWithText("250").assertDoesNotExist()
                compose.onNodeWithText("Название").performTextInput("Проверка формы OCR")
                compose.onNodeWithText("Калории, ккал").performScrollTo().performTextInput("200")
                compose.onNodeWithText("Белки, г").performScrollTo().performTextInput("10")
                compose.onNodeWithText("Жиры, г").performScrollTo().performTextInput("5")
                compose.onNodeWithText("Углеводы, г").performScrollTo().performTextInput("20")
                compose.onNodeWithText("Порция, г").performScrollTo().performTextInput("100")
                compose.onNodeWithText("Сохранить").performClick()
                compose.waitUntil(10_000) {
                    compose.onAllNodes(hasContentDescription("Добавить на обед")).fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithContentDescription("Добавить на обед").performScrollTo().performClick()
                compose.onNodeWithText("Создать").performClick()
                compose.onNodeWithText("Проверка формы OCR").assertDoesNotExist()
            }
        } finally {
            instrumentation.removeMonitor(cameraUnavailable)
            prefs.edit().apply { if (original == null) remove("state") else putString("state", original) }.commit()
            val db = DiaryDatabase.get(context).openHelper.writableDatabase
            db.execSQL("DELETE FROM foods WHERE name = ?", arrayOf("Проверка формы OCR"))
            db.execSQL("DELETE FROM diary_entries WHERE name = ?", arrayOf("Проверка формы OCR"))
        }
    }
}
