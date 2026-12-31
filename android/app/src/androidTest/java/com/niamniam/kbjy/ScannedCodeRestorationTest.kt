package com.niamniam.kbjy

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import com.niamniam.kbjy.data.DiaryDatabase
import com.niamniam.kbjy.data.Food
import com.niamniam.kbjy.data.FoodBarcode
import com.niamniam.kbjy.profile.*
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ScannedCodeRestorationTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun unknownScanCanUseAnExistingFoodWithoutCreatingAnEntry() = withCards { first, second, code ->
        val monitor = barcodeCaptureMonitor(InstrumentationRegistry.getInstrumentation(), code, BarcodeFormat.EAN_13)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.addMonitor(monitor)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.onNodeWithContentDescription("Добавить на обед").performScrollTo().performClick()
                tap("Сканировать")
                tap("Открыть камеру")
                awaitText("Название")
                tap("Выбрать из моих блюд")
                compose.onNodeWithText("Поиск продукта").performTextInput(first.name.dropLast(2))
                tap(first.name)
                tap("Отмена")
                check(owner(code) == null)
                tap("Выбрать из моих блюд")
                compose.onNodeWithText("Поиск продукта").performTextInput(second.name.dropLast(2))
                tap(second.name)
                scenario.recreate()
                awaitText("Привязать код")
                tap("Привязать код")
                awaitText("Размер одной порции, г")
                assertEquals(second.id, owner(code))
            }
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.onNodeWithContentDescription("Добавить на обед").performScrollTo().performClick()
                tap("Сканировать")
                tap("Открыть камеру")
                awaitText("Размер одной порции, г")
                compose.onNode(hasText(second.name) and hasAnyAncestor(isDialog())).assertExists()
                compose.onNodeWithText("Название").assertDoesNotExist()
            }
        } finally { instrumentation.removeMonitor(monitor) }
    }

    @Test fun replacingACodeRequiresTransferConfirmationAndUnlinkOnlyRemovesThatCode() = withCards { first, second, code ->
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val dao = DiaryDatabase.get(instrumentation.targetContext).diaryDao()
        val old = "OLD-${System.nanoTime()}"
        runBlocking {
            dao.insertBarcode(FoodBarcode(code, first.id))
            dao.insertBarcode(FoodBarcode(old, second.id))
        }
        val monitor = barcodeCaptureMonitor(instrumentation, code, BarcodeFormat.EAN_13)
        instrumentation.addMonitor(monitor)
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.onNodeWithText("Мои блюда").performScrollTo().performClick()
                compose.onNodeWithText("Поиск").performTextInput(second.name.dropLast(2))
                awaitText(second.name)
                tap(second.name)
                awaitText("Источник")
                compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Штрихкоды"))
                fun replace() {
                    awaitText("Заменить")
                    compose.onNodeWithText("Заменить").performScrollTo().performClick()
                    awaitText("Открыть камеру")
                    tap("Открыть камеру")
                    awaitText("Заменить код")
                    tap("Заменить код")
                    awaitText("Перенести код")
                    compose.onNodeWithText(first.name, substring = true).assertExists()
                }
                replace()
                tap("Отмена")
                assertEquals(first.id, owner(code))
                assertEquals(second.id, owner(old))
                replace()
                tap("Перенести код")
                compose.waitUntil(10_000) { owner(code) == second.id }
                assertEquals(null, owner(old))
                awaitText(code)
                awaitText("Отвязать")
                compose.onNodeWithText("Отвязать").performScrollTo().performClick()
                awaitText("Отвязать код")
                tap("Отвязать код")
                compose.waitUntil(10_000) { owner(code) == null }
            }
        } finally { instrumentation.removeMonitor(monitor) }
    }

    private fun tap(text: String) = compose.onNodeWithText(text).performClick()

    private fun awaitText(text: String) {
        compose.waitUntil(20_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun owner(code: String) = runBlocking {
        DiaryDatabase.get(InstrumentationRegistry.getInstrumentation().targetContext).diaryDao().findByBarcode(code)?.id
    }

    private fun withCards(test: (Food, Food, String) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("profile", 0)
        val original = prefs.getString("state", null)
        val db = DiaryDatabase.get(context)
        val dao = db.diaryDao()
        val code = "5901234123457"
        val today = LocalDate.now().toString()
        val before = runBlocking { dao.entriesBetween(today, today) }
        check(owner(code) == null)
        fun card(title: String): Food {
            // Partial queries may shorten a word, but numbers must match in full.
            val food = Food(0, "$title ${System.nanoTime()} тестовый", "г", 70.0, 4.0, 3.0, 6.0)
            return food.copy(id = runBlocking { dao.insertFood(food) })
        }
        val a = card("Кефир")
        val b = card("Молоко")
        try {
            ProfileStore(context).save(Profile(Sex.MALE, 30, 175.0, 75.0, 1.2, AppLanguage.RUSSIAN, AppTheme.LIGHT),
                DailyGoal(2000.0, 100.0, 70.0, 200.0, null))
            test(a, b, code)
            assertEquals(before, runBlocking { dao.entriesBetween(today, today) })
        } finally {
            prefs.edit().putString("state", original).commit()
            runBlocking { db.deletePersonalFood(a.id); db.deletePersonalFood(b.id) }
        }
    }

    @Test
    fun scannedUpcReopensSavedEanCardWithOriginalPortion() {
        checkSavedCode("0797589001046", "797589001046", BarcodeFormat.UPC_A)
    }

    @Test
    fun previousQrLinkStillOpensOnlyItsSavedCard() {
        val code = "https://example.org/legacy-${System.nanoTime()}"
        checkSavedCode(code, code, BarcodeFormat.QR_CODE)
    }

    private fun checkSavedCode(code: String, printed: String, format: BarcodeFormat) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("profile", 0)
        val original = prefs.getString("state", null)
        val database = DiaryDatabase.get(context)
        val dao = database.diaryDao()
        val name = "Сохранённый товар для проверки каталога"
        val id = runBlocking {
            check(dao.findByBarcode(code) == null)
            dao.insertFood(Food(name = name, unit = "г", caloriesPer100 = 70.0, proteinPer100 = 4.0,
                fatPer100 = 3.0, carbohydratePer100 = 5.0, defaultPortion = 250.0)).also {
                dao.insertBarcode(FoodBarcode(code, it))
            }
        }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val monitor = barcodeCaptureMonitor(instrumentation, printed, format)
        instrumentation.addMonitor(monitor)
        try {
            ProfileStore(context).save(Profile(Sex.MALE, 30, 175.0, 75.0, 1.2, AppLanguage.RUSSIAN, AppTheme.LIGHT), null)
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.onNodeWithContentDescription("Добавить на обед").performScrollTo().performClick()
                compose.onNodeWithText("Сканировать").performClick()
                compose.onNodeWithText("Открыть камеру").performClick()
                compose.waitUntil(20_000) {
                    compose.onAllNodesWithText("Размер одной порции, г").fetchSemanticsNodes().isNotEmpty()
                }
                val dialog = hasAnyAncestor(isDialog())
                compose.onNode(hasText("250") and dialog).assertExists()
                compose.onNode(hasText(name) and dialog).assertExists()
            }
        } finally {
            instrumentation.removeMonitor(monitor)
            prefs.edit().putString("state", original).commit()
            val sql = database.openHelper.writableDatabase
            sql.execSQL("DELETE FROM food_barcodes WHERE code = ? AND foodId = ?", arrayOf<Any>(code, id))
            sql.execSQL("DELETE FROM foods WHERE id = ?", arrayOf(id))
        }
    }

    @Test
    fun unknownFormerBrandedUpcOpensManualEntryInsteadOfAGenericRecipe() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val prefs = context.getSharedPreferences("profile", 0)
        val original = prefs.getString("state", null)
        val dao = DiaryDatabase.get(context).diaryDao()
        runBlocking {
            check(dao.findByBarcode("797589001046") == null)
            check(dao.findByBarcode("0797589001046") == null)
        }
        val monitor = barcodeCaptureMonitor(instrumentation, "797589001046", BarcodeFormat.UPC_A)
        instrumentation.addMonitor(monitor)
        try {
            ProfileStore(context).save(
                Profile(Sex.MALE, 30, 175.0, 75.0, 1.2, AppLanguage.RUSSIAN, AppTheme.LIGHT),
                DailyGoal(2000.0, 100.0, 70.0, 200.0, null),
            )
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.onNodeWithContentDescription("Добавить на обед").performScrollTo().performClick()
                compose.onNodeWithText("Сканировать").performClick()
                compose.onNodeWithText("Сканировать штрихкод или QR-код").assertExists()
                compose.onNodeWithText("Открыть камеру").performClick()
                compose.waitUntil(20_000) {
                    compose.onAllNodesWithText("Название").fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithText("Считать этикетку").performScrollTo().assertExists()
                compose.onNodeWithText("Размер одной порции, г").assertDoesNotExist()
            }
        } finally {
            instrumentation.removeMonitor(monitor)
            prefs.edit().putString("state", original).commit()
        }
    }

    @Test
    fun promoQrAloneDoesNotStartANewProductOrOpenALink() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val prefs = context.getSharedPreferences("profile", 0)
        val original = prefs.getString("state", null)
        val monitor = barcodeCaptureMonitor(instrumentation, "https://example.org/promo", BarcodeFormat.QR_CODE)
        instrumentation.addMonitor(monitor)
        try {
            ProfileStore(context).save(
                Profile(Sex.MALE, 30, 175.0, 75.0, 1.2, AppLanguage.RUSSIAN, AppTheme.LIGHT),
                DailyGoal(2000.0, 100.0, 70.0, 200.0, null),
            )
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.onNodeWithContentDescription("Добавить на обед").performScrollTo().performClick()
                compose.onNodeWithText("Сканировать").performClick()
                compose.onNodeWithText("Открыть камеру").performClick()
                val message = "QR-код прочитан. Для поиска товара снимите штрихкод."
                compose.waitUntil(20_000) {
                    compose.onAllNodesWithText(message).fetchSemanticsNodes().isNotEmpty() ||
                        compose.onAllNodesWithText("Название").fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithText(message).assertExists()
                compose.onNodeWithText("Название").assertDoesNotExist()
                compose.onNodeWithText("Ввести вручную").assertExists()
            }
        } finally {
            instrumentation.removeMonitor(monitor)
            prefs.edit().putString("state", original).commit()
        }
    }

    @Test
    fun unknownQrReopensTheProductSavedFromACorrectedLabel() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val prefs = context.getSharedPreferences("profile", 0)
        val original = prefs.getString("state", null)
        val code = "NIAMNIAM-RESTORE-${System.nanoTime()}"
        val name = "Проверка QR и этикетки ${System.nanoTime()}"
        val next = "Второй продукт ${System.nanoTime()}"
        val dao = DiaryDatabase.get(context).diaryDao()
        ProfileStore(context).save(
            Profile(Sex.MALE, 30, 175.0, 75.0, 1.2, AppLanguage.RUSSIAN, AppTheme.LIGHT),
            DailyGoal(2000.0, 100.0, 70.0, 200.0, null),
        )
        val monitor = barcodeCaptureMonitor(instrumentation, code, BarcodeFormat.QR_CODE, labelFixture = "nutrition-ru.png")
        instrumentation.addMonitor(monitor)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.onNodeWithContentDescription("Добавить на обед").performScrollTo().performClick()
                compose.onNodeWithText("Сканировать").performClick()
                compose.onNodeWithText("Открыть камеру").performClick()
                compose.waitUntil(20_000) {
                    compose.onAllNodes(hasText("Название")).fetchSemanticsNodes().isNotEmpty()
                }
                scenario.recreate()
                compose.onNodeWithText("Название").performTextInput(name)
                compose.onNodeWithText("Порция, г").performScrollTo().performTextInput("50")
                compose.onNodeWithText("Считать этикетку").performScrollTo().performClick()
                compose.onNodeWithText("Открыть камеру").performClick()
                compose.waitUntil(10_000) { compose.onAllNodesWithText("Распознать").fetchSemanticsNodes().isNotEmpty() }
                scenario.recreate()
                compose.onNodeWithText("Выделите таблицу").assertExists()
                compose.onNodeWithText("Распознать").performClick()
                compose.waitUntil(20_000) {
                    compose.onAllNodesWithText("Проверьте все распознанные значения по этикетке.")
                        .fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithText(name).assertExists()
                fun assertNutrition(expectedFat: String) {
                    mapOf("Калории, ккал" to "120", "Белки, г" to "5", "Жиры, г" to expectedFat,
                        "Углеводы, г" to "20", "Порция, г" to "50").forEach { (label, expected) ->
                        val field = compose.onNodeWithText(label).performScrollTo().fetchSemanticsNode()
                        assertEquals(label, expected, field.config[androidx.compose.ui.semantics.SemanticsProperties.EditableText].text)
                    }
                }
                compose.onNodeWithContentDescription("Фрагмент этикетки").performScrollTo().assertExists()
                assertNutrition("3")
                compose.onNodeWithText("Жиры, г").performScrollTo().performTextReplacement("3,5")
                assertNutrition("3,5")
                compose.onNodeWithText("Сохранить").performClick()
                compose.waitUntil(10_000) { runBlocking { dao.findByBarcode(code) } != null }
                compose.waitUntil(5_000) { !java.io.File(context.cacheDir, "camera/capture.jpg").exists() }
                val saved = checkNotNull(runBlocking { dao.findByBarcode(code) })
                assertEquals(name, saved.name)
                assertEquals(120.0, saved.caloriesPer100, 0.0)
                assertEquals(5.0, saved.proteinPer100, 0.0)
                assertEquals(3.5, saved.fatPer100, 0.0)
                assertEquals(20.0, saved.carbohydratePer100, 0.0)
                assertEquals(50.0, saved.defaultPortion)
                val today = LocalDate.now().toString()
                val lunch = runBlocking { dao.entriesBetween(today, today) }.single { it.name == name }
                assertEquals("lunch", lunch.meal)
                assertEquals(60.0, lunch.calories, 0.0)
                assertEquals(50.0, lunch.amount, 0.0)
                assertEquals(2.5, lunch.protein, 0.0)
                assertEquals(1.75, lunch.fat, 0.0)
                assertEquals(10.0, lunch.carbohydrate, 0.0)

                compose.waitUntil(10_000) { compose.onAllNodes(hasContentDescription("Добавить на обед")).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithContentDescription("Добавить на обед").performScrollTo().performClick()
                compose.onNodeWithText("Создать").performClick()
                compose.onNodeWithText(name).assertDoesNotExist()
                compose.onNodeWithText("Проверьте все распознанные значения по этикетке.").assertDoesNotExist()
                mapOf("Название" to next, "Калории, ккал" to "173", "Белки, г" to "11", "Жиры, г" to "5",
                    "Углеводы, г" to "21", "Порция, г" to "125").forEach { (label, value) ->
                    val field = compose.onNodeWithText(label).performScrollTo()
                    assertEquals("", field.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.EditableText].text)
                    field.performTextInput(value)
                }
                compose.onNodeWithText("Сохранить").performClick()
                compose.waitUntil(10_000) { runBlocking { dao.entriesBetween(today, today).any { it.name == next } } }
                assertEquals(saved, runBlocking { dao.findByBarcode(code) })
                assertEquals(lunch, runBlocking { dao.entriesBetween(today, today).single { it.name == name } })

                compose.waitUntil(10_000) { compose.onAllNodes(hasContentDescription("Добавить на обед")).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithContentDescription("Добавить на обед").performScrollTo().performClick()
                compose.onNodeWithText("Сканировать").performClick()
                compose.onNodeWithText("Открыть камеру").performClick()
                compose.waitUntil(20_000) {
                    compose.onAllNodesWithText("Размер одной порции, г").fetchSemanticsNodes().isNotEmpty()
                }
                val inPortionDialog = hasAnyAncestor(isDialog())
                compose.onNode(hasText(name) and inPortionDialog).assertExists()
                compose.onNode(hasText("50") and inPortionDialog).assertExists()
                compose.onNode(hasText("Отмена") and inPortionDialog).performClick()
                compose.onNodeWithText("Поиск").performTextInput("Проверка QR и этикетки")
                compose.waitUntil(10_000) { compose.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText(name).assertExists()
            }
        } finally {
            instrumentation.removeMonitor(monitor)
            prefs.edit().apply { if (original == null) remove("state") else putString("state", original) }.commit()
            val sql = DiaryDatabase.get(context).openHelper.writableDatabase
            sql.execSQL("DELETE FROM food_barcodes WHERE code = ?", arrayOf(code))
            sql.execSQL("DELETE FROM foods WHERE name = ?", arrayOf(name))
            sql.execSQL("DELETE FROM diary_entries WHERE name = ?", arrayOf(name))
            sql.execSQL("DELETE FROM foods WHERE name = ?", arrayOf(next))
            sql.execSQL("DELETE FROM diary_entries WHERE name = ?", arrayOf(next))
        }
    }

    @Test fun conflictingCodeKeepsDraftAndOpensOriginalOnlyOnRequest() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val prefs = context.getSharedPreferences("profile", 0)
        val original = prefs.getString("state", null)
        val code = "DUPLICATE-${System.nanoTime()}"
        val draft = "Черновик $code"
        val saved = "Сохранённый $code"
        val database = DiaryDatabase.get(context)
        val dao = database.diaryDao()
        val monitor = barcodeCaptureMonitor(instrumentation, code, BarcodeFormat.QR_CODE)
        instrumentation.addMonitor(monitor)
        try {
            ProfileStore(context).save(
                Profile(Sex.MALE, 30, 175.0, 75.0, 1.2, AppLanguage.RUSSIAN, AppTheme.LIGHT),
                DailyGoal(2000.0, 100.0, 70.0, 200.0, null),
            )
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.onNodeWithContentDescription("Добавить на обед").performScrollTo().performClick()
                compose.onNodeWithText("Сканировать").performClick()
                compose.onNodeWithText("Открыть камеру").performClick()
                compose.waitUntil(20_000) { compose.onAllNodesWithText("Название").fetchSemanticsNodes().isNotEmpty() }
                mapOf("Название" to draft, "Калории, ккал" to "173", "Белки, г" to "11", "Жиры, г" to "5",
                    "Углеводы, г" to "21", "Порция, г" to "125").forEach { (label, value) ->
                    compose.onNodeWithText(label).performScrollTo().performTextInput(value)
                }
                runBlocking {
                    val id = dao.insertFood(Food(0, saved, "г", 70.0, 4.0, 3.0, 5.0, 250.0))
                    dao.insertBarcode(FoodBarcode(code, id))
                }
                fun save() {
                    compose.onNodeWithText("Сохранить").performClick()
                    compose.waitUntil(10_000) { compose.onAllNodesWithText("Код уже используется").fetchSemanticsNodes().isNotEmpty() }
                }
                save()
                scenario.recreate()
                compose.onNodeWithText("Продолжить ввод").performClick()
                compose.onNodeWithText(draft).assertExists()
                compose.onNodeWithText("125").assertExists()
                save()
                compose.onNodeWithText("Открыть сохранённый продукт").performClick()
                compose.onNode(hasText(saved) and hasAnyAncestor(isDialog())).assertExists()
                compose.onNode(hasText("250") and hasAnyAncestor(isDialog())).assertExists()
                val today = LocalDate.now().toString()
                assertEquals(saved, runBlocking { dao.findByBarcode(code) }?.name)
                assertEquals(0, runBlocking { dao.entriesBetween(today, today).count { it.name == draft } })
            }
        } finally {
            instrumentation.removeMonitor(monitor)
            prefs.edit().putString("state", original).commit()
            val sql = database.openHelper.writableDatabase
            sql.execSQL("DELETE FROM food_barcodes WHERE code = ?", arrayOf(code))
            sql.execSQL("DELETE FROM foods WHERE name IN (?, ?)", arrayOf(saved, draft))
            sql.execSQL("DELETE FROM diary_entries WHERE name = ?", arrayOf(draft))
        }
    }

    @Test fun twoBarcodesKeepChoiceAfterRotationAndAllowRescan() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val prefs = context.getSharedPreferences("profile", 0)
        val prior = prefs.getString("state", null)
        val first = "4006381333931"
        val second = "0797589001046"
        val monitor = barcodeCaptureMonitor(instrumentation, first, BarcodeFormat.EAN_13, secondCode = second, cancelFirst = true)
        instrumentation.addMonitor(monitor)
        try {
            ProfileStore(context).save(
                Profile(Sex.MALE, 30, 175.0, 75.0, 1.2, AppLanguage.RUSSIAN, AppTheme.LIGHT),
                DailyGoal(2000.0, 100.0, 70.0, 200.0, null),
            )
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.onNodeWithContentDescription("Добавить на обед").performScrollTo().performClick()
                compose.onNodeWithText("Сканировать").performClick()
                compose.onNodeWithText("Открыть камеру").performClick()
                compose.waitUntil(5_000) {
                    compose.onAllNodesWithText("Снимок не получен.", substring = true).fetchSemanticsNodes().isNotEmpty()
                }
                fun scan() {
                    compose.onNodeWithText("Открыть камеру").performClick()
                    compose.waitUntil(15_000) { compose.onAllNodesWithText("Выберите код").fetchSemanticsNodes().isNotEmpty() }
                }
                scan()
                scenario.recreate()
                compose.onNodeWithText(first).assertExists()
                // Some ML Kit versions report an EAN starting with zero as a 12-digit UPC-A.
                val secondOption = hasText(second) or hasText(second.drop(1))
                compose.onNode(secondOption).assertExists()
                compose.onNodeWithText("Сканировать ещё раз").performClick()
                scan()
                compose.onNode(secondOption).performClick()
                compose.waitUntil(10_000) { compose.onAllNodesWithText("Название").fetchSemanticsNodes().isNotEmpty() }
            }
        } finally {
            instrumentation.removeMonitor(monitor)
            prefs.edit().putString("state", prior).commit()
        }
    }
}

internal fun barcodeCaptureMonitor(
    instrumentation: Instrumentation,
    code: String,
    format: BarcodeFormat,
    labelFixture: String? = null,
    secondCode: String? = null,
    cancelFirst: Boolean = false,
) = object : Instrumentation.ActivityMonitor() {
    private var captures = 0

    override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
        if (intent.action != MediaStore.ACTION_IMAGE_CAPTURE) return null
        @Suppress("DEPRECATION")
        val output = intent.getParcelableExtra<Uri>(MediaStore.EXTRA_OUTPUT)!!
        captures++
        if (cancelFirst && captures == 1) return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
        if (labelFixture != null && captures == 2) {
            instrumentation.context.assets.open("ocr/$labelFixture").use { label ->
                checkNotNull(instrumentation.targetContext.contentResolver.openOutputStream(output)).use { label.copyTo(it) }
            }
            return Instrumentation.ActivityResult(Activity.RESULT_OK, null)
        }
        val bitmap = Bitmap.createBitmap(900, 900, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.WHITE)
        for ((i, value) in listOfNotNull(code, secondCode).withIndex()) {
            val matrix = MultiFormatWriter().encode(value, format, 800, if (secondCode == null) 800 else 300)
            val pixels = IntArray(matrix.width * matrix.height) { index ->
                if (matrix[index % matrix.width, index / matrix.width]) android.graphics.Color.BLACK
                else android.graphics.Color.WHITE
            }
            bitmap.setPixels(pixels, 0, matrix.width, 50, 50 + 450 * i, matrix.width, matrix.height)
        }
        try {
            instrumentation.targetContext.contentResolver.openOutputStream(output)!!.use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        } finally {
            bitmap.recycle()
        }
        return Instrumentation.ActivityResult(Activity.RESULT_OK, null)
    }
}
