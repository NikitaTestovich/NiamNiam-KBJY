package com.niamniam.kbjy

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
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
import com.niamniam.kbjy.profile.AppTheme
import com.niamniam.kbjy.profile.NiamNiamTheme
import com.niamniam.kbjy.scanner.*
import com.niamniam.kbjy.update.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import java.io.File
import org.junit.Rule
import org.junit.Test

/** Run after Upgrade073Test on the isolated emulator copy. All visible records are fixtures. */
class AcceptanceVisualTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private enum class Page { CARD, UPDATES, PREVIEW, LABEL, CODES, CROP }
    private val db by lazy { DiaryDatabase.get(context) }
    private val juice = Food(11, "Яблочный сок / Apple juice", "ml", 45.0, 0.5, 0.0, 10.75,
        defaultPortion = 250.0, defaultIsDrink = true, source = FoodSource.LOCAL_LABEL)
    private val file by lazy { File(context.cacheDir, "review073.png") }

    @Composable
    private fun PreviewPage(page: Page, english: Boolean) {
        when (page) {
            Page.CARD -> MyFoodsScreen(listOf(juice), english, {}, {}, {}, onSuggest = {}, database = db)
            Page.PREVIEW -> Column(Modifier.fillMaxSize().padding(20.dp)) {
                val new = juice.copy(id = 0, name = if (english) "Pear juice" else "Грушевый сок")
                val next = juice.copy(caloriesPer100 = 48.0, carbohydratePer100 = 11.5)
                val snap = CatalogSnapshot(3, listOf(SharedCatalogFood("new", new), SharedCatalogFood("juice", next)))
                val update = AvailableCatalog(snap, listOf(CatalogChange("new", null, new), CatalogChange("juice", juice, next)))
                androidx.compose.material3.Text(if (english) "Dish catalog updates" else "Обновление блюд")
                CatalogUpdateSection(english, { update }, { error("review only") }, { true }, 5655, CatalogInstallInfo(1, 1798000000000L))
            }
            Page.CROP -> LabelCropScreen(file, LabelFrame(), english, { _, _ -> }, {}, {}, { error("photo") })
            Page.LABEL -> Column {
                BackButton(english, onClick = {})
                ManualFoodScreen(onSave = {}, english = english, onReadLabel = {},
                    suggestedName = StarterCatalog.displayName(juice.name, english),
                    recognized = ParsedLabel(LabelBasis.PER_100_GRAMS, 120.0, 5.0, null, 149.0))
            }
            Page.CODES -> Box(Modifier.padding(16.dp)) { BarcodeScreen(english, {}, {}, { true }) }
            Page.UPDATES -> UpdatesScreen(english, {}, check = { error("Offline review") }, builtInCount = 5655)
        }
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        // Include system insets, dialogs and the keyboard, which a Compose node capture omits.
        android.os.SystemClock.sleep(600)
        check(compose.activity.hasWindowFocus() ||
            compose.onAllNodesWithTag("diary-sheet").fetchSemanticsNodes().isNotEmpty() ||
            compose.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty())
        val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            context.openFileOutput("review-$name.png", 0).use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally { bitmap.recycle() }
    }

    @Test @DemoDataCommand
    fun review() {
        check(context.packageName == "com.niamniam.kbjy.accept073rev2")
        check(android.os.Build.MODEL.contains("sdk", ignoreCase = true))
        // The test host must use the same keyboard policy as MainActivity.
        compose.runOnUiThread {
            @Suppress("DEPRECATION")
            compose.activity.window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        instrumentation.context.assets.open("ocr/nutrition-ru.png").use { input -> file.outputStream().use { input.copyTo(it) } }
        val large = InstrumentationRegistry.getArguments().getString("large") == "true"
        val page = mutableStateOf(Page.CARD)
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
                                val d = LocalDensity.current
                                CompositionLocalProvider(LocalDensity provides Density(d.density, if (large) 1.35f else 1f)) { PreviewPage(page.value, en.value) }
                            }
                        }
                    }
                }
            }
            for (palette in AppTheme.entries) for (english in listOf(false, true)) {
                val prefix = (if (large) "large-" else "") + palette.name.lowercase() + if (english) "-en" else "-ru"
                if (large && (palette != AppTheme.LIGHT || english)) continue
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
                show(Page.CARD)
                compose.onNodeWithText(label("Яблочный сок", "Apple juice")).performClick()
                awaitText("4006381333931")
                capture("$prefix-card")
                val unlink = compose.onAllNodesWithText(label("Отвязать", "Unlink"))[0]
                unlink.performScrollTo().performClick()
                awaitText(label("Отвязать код", "Unlink code"))
                capture("$prefix-unlink")
                compose.onNodeWithText(label("Отмена", "Cancel")).performClick()
                show(Page.CROP)
                awaitText(label("Распознать", "Recognize"))
                capture("$prefix-crop")
                show(Page.PREVIEW)
                compose.onNodeWithText(label("Проверить", "Check")).performClick()
                awaitText(label("Скачать", "Download"))
                compose.onNodeWithText(label("Исправленные", "Corrected")).performClick()
                capture("$prefix-preview")
                compose.onNodeWithText(label("Отмена", "Cancel")).performClick()
                show(Page.UPDATES)
                awaitText(label("Проверить", "Check"))
                compose.onNodeWithText(label("Проверить", "Check")).performScrollTo().assertIsEnabled()
                capture("$prefix-updates")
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
            }
        } finally {
            instrumentation.removeMonitor(monitor)
            file.delete()
        }
    }
}
