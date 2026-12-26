package com.niamniam.kbjy

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.google.zxing.BarcodeFormat
import com.niamniam.kbjy.data.*
import com.niamniam.kbjy.diary.DiaryEntryEditor
import com.niamniam.kbjy.privacy.PrivacyScreen
import com.niamniam.kbjy.privacy.TemporaryFiles
import com.niamniam.kbjy.profile.AppTheme
import com.niamniam.kbjy.profile.DailyGoal
import com.niamniam.kbjy.profile.NiamNiamTheme
import com.niamniam.kbjy.scanner.*
import com.niamniam.kbjy.update.UpdatesScreen
import java.io.File
import org.junit.Rule
import org.junit.Test

/** Explicit emulator-only review. All visible records are fixtures, including the camera response. */
class VisualReview072Test {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private enum class Page { EMPTY, FULL, FAVORITES, MOVE, LABEL, CODES, PRIVACY, UPDATES }
    private val date = "2026-12-19"
    private val juice = Food(1, "Яблочный сок с мякотью и экстрактом шиповника / Apple juice with pulp and rosehip extract",
        "ml", 45.0, 0.5, 0.0, 10.75)
    private val foods = listOf(juice, Food(2, "Омлет с овощами и сливочным сыром / Vegetable and cream cheese omelette",
        "g", 180.0, 11.0, 13.0, 4.75))
    private val drink = juice.entry(date, 250.0, "breakfast").copy(id = 1)
    private val entries = listOf(drink, foods.last().entry(date, 150.0, "lunch").copy(id = 2),
        DiaryEntry(3, date, WATER_MEAL, "Вода", 300.0, "ml", 0.0, 0.0, 0.0, 0.0, 300.0))

    @Composable
    private fun PreviewPage(page: Page, english: Boolean, cache: TemporaryFiles) {
        when (page) {
            Page.EMPTY, Page.FULL -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                val rows = if (page == Page.EMPTY) emptyList() else entries
                val totals = DiaryTotals.sum(rows.map { DiaryItem(it.calories, it.protein, it.fat, it.carbohydrate, it.drinkMl) })
                TodaySummary(totals, DailyGoal(2100.0, 100.0, 70.0, 250.0, 2000.0), english)
                TodayLog(date, rows, 2000.0, english, {}, {}, {}, {}, {})
            }
            Page.FAVORITES -> LazyColumn(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                favoriteFoodsSection(foods, english, true, {}, {}, { _, _ -> }, {})
            }
            Page.MOVE -> DiaryEntryEditor(drink, english, {}, {})
            Page.LABEL -> Column {
                BackButton(english, onClick = {})
                ManualFoodScreen(onSave = {}, english = english, onReadLabel = {},
                    suggestedName = StarterCatalog.displayName(juice.name, english),
                    recognized = ParsedLabel(LabelBasis.PER_100_GRAMS, 120.0, 5.0, null, 149.0))
            }
            Page.CODES -> Box(Modifier.padding(16.dp)) { BarcodeScreen(english, {}, {}, { true }) }
            Page.PRIVACY -> PrivacyScreen(english, {}, cache)
            Page.UPDATES -> UpdatesScreen(english, {}, check = { error("Offline review") }, builtInCount = 5655)
        }
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        // Include system insets, dialogs and the keyboard, which a Compose node capture omits.
        android.os.SystemClock.sleep(600)
        check(compose.activity.hasWindowFocus() || compose.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty())
        val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            context.openFileOutput("review-$name.png", 0).use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally { bitmap.recycle() }
    }

    @Test @DemoDataCommand
    fun review() {
        check(context.packageName == "com.niamniam.kbjy.visual072")
        // The test host must use the same keyboard policy as MainActivity.
        compose.runOnUiThread {
            @Suppress("DEPRECATION")
            compose.activity.window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        val cache = TemporaryFiles(File(context.cacheDir, "review"))
        val page = mutableStateOf(Page.EMPTY)
        val theme = mutableStateOf(AppTheme.LIGHT)
        val en = mutableStateOf(false)
        val monitor = barcodeCaptureMonitor(instrumentation, "4006381333931", BarcodeFormat.EAN_13, secondCode = "0797589001046")
        instrumentation.addMonitor(monitor)
        try {
            compose.setContent {
                key(theme.value, en.value, page.value) {
                    val light = theme.value == AppTheme.LIGHT
                    SideEffect {
                        val window = compose.activity.window
                        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
                            isAppearanceLightStatusBars = light
                            isAppearanceLightNavigationBars = light
                        }
                    }
                    NiamNiamTheme(theme.value) {
                        Scaffold { insets ->
                            Surface(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets)) {
                                PreviewPage(page.value, en.value, cache)
                            }
                        }
                    }
                }
            }
            for (palette in AppTheme.entries) for (english in listOf(false, true)) {
                val prefix = palette.name.lowercase() + if (english) "-en" else "-ru"
                fun label(ru: String, us: String) = if (english) us else ru
                fun show(target: Page) {
                    compose.runOnIdle {
                        theme.value = palette
                        en.value = english
                        page.value = target
                    }
                    compose.waitForIdle()
                }
                fun awaitText(text: String) {
                    compose.waitUntil(15_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
                }
                show(Page.EMPTY)
                compose.onNodeWithTag("calories-consumed").assertTextEquals("0")
                capture("$prefix-empty")
                show(Page.FULL)
                compose.onNodeWithTag("calories-consumed").assertTextEquals(label("382,5", "382.5")).assertIsDisplayed()
                compose.onNodeWithTag("fluid-details").assertHasClickAction()
                capture("$prefix-full")
                compose.onNodeWithTag("fluid-details").performScrollTo().performClick()
                compose.onNodeWithTag("today-water-entry-1").performScrollTo().assertIsDisplayed()
                compose.onNodeWithText(drinkDetail(drink, english)).assertExists()
                capture("$prefix-drinks")
                show(Page.FAVORITES)
                val title = StarterCatalog.displayName(juice.name, english)
                compose.onNodeWithContentDescription(label("Убрать из избранного", "Remove from favorites") + " · " + title)
                    .assertHasClickAction().assertIsDisplayed()
                capture("$prefix-favorites")
                show(Page.MOVE)
                compose.onNodeWithTag("move-previous").performClick()
                compose.onNodeWithText(label("Обед", "Lunch")).performClick().assertIsSelected()
                compose.onNodeWithText(label("Сохранить", "Save")).assertIsDisplayed().assertIsEnabled()
                compose.onNodeWithText(label("Жидкость: 250 мл", "Fluid: 250 ml")).assertExists()
                capture("$prefix-move")
                show(Page.LABEL)
                val fat = compose.onNodeWithText(label("Жиры, г", "Fat, g"))
                fat.performScrollTo()
                compose.onNodeWithText(label("Значение не распознано.", "Value missing."), substring = true).assertExists()
                compose.onNodeWithText(label("Значение проверено", "I checked this value")).performScrollTo().assertHasClickAction()
                capture("$prefix-label")
                fat.performScrollTo().performClick().assertIsFocused()
                compose.waitUntil(5_000) {
                    compose.runOnUiThread {
                        ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
                            ?.isVisible(WindowInsetsCompat.Type.ime()) == true
                    }
                }
                compose.onNodeWithText(label("Назад", "Back")).assertIsDisplayed()
                fat.assertIsDisplayed()
                compose.onNodeWithText(label("Сохранить", "Save")).assertIsDisplayed()
                capture("$prefix-keyboard")
                compose.runOnUiThread {
                    androidx.core.view.WindowCompat.getInsetsController(compose.activity.window, compose.activity.window.decorView)
                        .hide(WindowInsetsCompat.Type.ime())
                }
                show(Page.CODES)
                compose.onNodeWithText(label("Открыть камеру", "Open camera")).performClick()
                awaitText(label("Выберите код", "Choose a code"))
                compose.onNodeWithText("4006381333931").assertIsDisplayed()
                capture("$prefix-codes")
                compose.onNodeWithText(label("Сканировать ещё раз", "Scan again")).performClick()
                show(Page.PRIVACY)
                awaitText(label("Снимки сканера", "Scanner photos"))
                compose.onNodeWithTag("clear-CAMERA").assertIsNotEnabled()
                capture("$prefix-privacy")
                show(Page.UPDATES)
                awaitText(label("Всего блюд в каталоге: 5655", "Total catalog items: 5655"))
                compose.onNodeWithText(label("Проверить", "Check")).performScrollTo().assertIsEnabled()
                capture("$prefix-updates")
            }
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }
}
