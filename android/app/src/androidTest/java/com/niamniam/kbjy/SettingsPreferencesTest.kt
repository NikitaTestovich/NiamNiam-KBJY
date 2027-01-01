package com.niamniam.kbjy

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.niamniam.kbjy.profile.AppLanguage
import com.niamniam.kbjy.profile.AppTheme
import com.niamniam.kbjy.profile.DailyGoal
import com.niamniam.kbjy.profile.DatedGoal
import com.niamniam.kbjy.profile.Profile
import com.niamniam.kbjy.profile.ProfileStore
import com.niamniam.kbjy.profile.Sex
import com.niamniam.kbjy.profile.WelcomeDraft
import com.niamniam.kbjy.data.DiaryEntry
import com.niamniam.kbjy.data.DiaryDatabase
import com.niamniam.kbjy.data.Food
import com.niamniam.kbjy.data.FoodSource
import com.niamniam.kbjy.data.favoriteKey
import kotlinx.coroutines.runBlocking
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SettingsPreferencesTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val profile = Profile(Sex.FEMALE, 33, 174.0, 73.0, 1.375, AppLanguage.RUSSIAN, AppTheme.LIGHT)

    @Test
    fun personalSectionsAndReplacementRecipe() = withProfile { store ->
        store.save(profile.copy(theme = AppTheme.DARK), null)
        val db = DiaryDatabase.get(InstrumentationRegistry.getInstrumentation().targetContext)
        val drink = Food(0, "Кефир с малиной и семенами льна", "мл", 54.0, 3.2, 1.0, 8.0,
            source = FoodSource.LOCAL_MANUAL)
        val id = runBlocking { db.diaryDao().insertFood(drink) }
        try {
            runBlocking { db.favoriteDao().setPinned(requireNotNull(drink.copy(id = id).favoriteKey()), true) }
            ActivityScenario.launch(MainActivity::class.java).use { activity ->
                compose.onNodeWithText("Настройки").performClick()
                compose.onNodeWithText("Продукты").performScrollTo().performClick()
                fun awaitLabel(label: String) = compose.waitUntil(15000) {
                    compose.onAllNodes(hasText(label, substring = true)).fetchSemanticsNodes().isNotEmpty()
                }
                awaitLabel("Избранное (")
                awaitLabel("Мои блюда (")
                awaitLabel("Базовые продукты")
                val favorites = compose.onNodeWithText("Избранное (", substring = true)
                val saved = compose.onNodeWithText("Мои блюда (", substring = true)
                // One label may wrap. The two buttons must still share a row.
                val left = favorites.assertIsDisplayed().getUnclippedBoundsInRoot()
                val right = saved.assertIsDisplayed().getUnclippedBoundsInRoot()
                check(left.right <= right.left && left.top < right.bottom && right.top < left.bottom) {
                    "Collections must be side by side: $left, $right"
                }
                compose.capturePreview("collections")
                favorites.performClick()
                compose.onNodeWithText(drink.name).assertExists()
                compose.onNodeWithText("54 ккал на 100 мл").assertExists()
                saved.performClick()
                compose.onNodeWithText(drink.name).assertExists()
                compose.onNodeWithText("Мои блюда · 54 ккал на 100 мл").performClick()
                compose.onNodeWithText("Пищевая ценность на 100 мл").assertExists()
                activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                compose.onNodeWithText("Поиск").performTextReplacement("белый рис с морковью и горошком")
                val rice = "Белый рис с морковью и горошком"
                awaitLabel(rice)
                compose.onNodeWithText(rice).performClick()
                compose.onNodeWithText("Рецепт NiamNiam").assertExists()
                compose.onNodeWithText("118,88 ккал").assertExists()
                captureCard(activity, "rice-card")
                activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                compose.onNodeWithText("Поиск").performTextReplacement("рис горохом морковью")
                awaitLabel("Белый рис с горохом и морковью")
                compose.onNodeWithText("Белый рис с горохом и морковью, с добавлением жира").assertDoesNotExist()
                compose.onNodeWithText("Белый рис с горохом и морковью, без добавления жира").assertExists()
                compose.onNodeWithText("Поиск").performTextReplacement("Белый рис с горохом и морковью, с добавлением жира")
                compose.onNodeWithText(rice).assertExists()
                compose.onNodeWithText(rice).performClick()
                compose.onNodeWithText("Рецепт NiamNiam").assertExists()
            }
        } finally {
            runBlocking { db.deletePersonalFood(id) }
        }
    }

    @Test
    fun settingsBrowseCatalogWithoutMealAndReturnToSearchAfterRecreation() = withProfile { store ->
        store.save(profile, DailyGoal(2100.0, 110.0, 65.0, 220.0, 1800.0))
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            compose.onNodeWithText("Настройки").performClick()
            compose.onNodeWithText("Продукты").performScrollTo().performClick()
            compose.onNodeWithText("Каталог продуктов").assertExists()
            compose.onNodeWithText("Добавить в дневник").assertDoesNotExist()
            compose.onNodeWithTag("food-tools").assertDoesNotExist()
            compose.waitUntil(15000) { compose.onAllNodes(hasText("Базовые продукты")).fetchSemanticsNodes().isNotEmpty() }
            compose.capturePreview("products")
            compose.onNodeWithText("Готовые блюда").performClick()
            compose.onNodeWithText("Поиск").performTextReplacement("бефстроганов")
            val name = hasText("Бефстроганов из говядины", substring = true)
            compose.waitUntil(10_000) { compose.onAllNodes(name).fetchSemanticsNodes().isNotEmpty() }
            compose.onAllNodes(name)[0].performClick()
            compose.onNodeWithText("Карточка продукта").assertExists()
            compose.onNodeWithText("Пищевая ценность на 100 г").assertExists()
            captureCard(activity, "meal-card")
            activity.recreate()
            compose.onNodeWithText("Пищевая ценность на 100 г").assertExists()
            activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithText("бефстроганов").assertExists()
            compose.onNodeWithText("Поиск").performTextReplacement("")
            compose.onNodeWithText("Готовые блюда").assertIsSelected()
            compose.onNodeWithText("Назад").performClick()
            compose.onNodeWithText("Продукты").assertExists()
        }
    }

    @Test
    fun lunchToolsKeepMealAndSearchInBothLanguages() = withProfile { store ->
        for (english in listOf(false, true)) {
            val language = if (english) AppLanguage.ENGLISH else AppLanguage.RUSSIAN
            store.save(profile.copy(language = language), null)
            ActivityScenario.launch(MainActivity::class.java).use { activity ->
                compose.onNodeWithContentDescription(if (english) "Add to lunch" else "Добавить на обед")
                    .performScrollTo().performClick()
                val title = if (english) "Lunch" else "Обед"
                val search = if (english) "Search" else "Поиск"
                val actions = if (english) listOf("Create", "Scan", "Recipe") else listOf("Создать", "Сканировать", "Рецепт")
                val bounds = actions.map { compose.onNodeWithText(it).assertIsDisplayed().getUnclippedBoundsInRoot() }
                check(bounds.zipWithNext().all { (a, b) -> a.right <= b.left && a.top == b.top && a.bottom == b.bottom })
                check(compose.onNodeWithText(search).getUnclippedBoundsInRoot().bottom <= bounds.first().top)
                compose.capturePreview(if (english) "pick-en" else "pick-ru")
                val query = if (english) "apple" else "яблоко"
                compose.onNodeWithText(search).performTextReplacement(query)
                for (action in actions) {
                    compose.onNodeWithText(action).performClick()
                    compose.onNodeWithTag("food-tools").assertDoesNotExist()
                    activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                    compose.onNodeWithText(title).assertIsDisplayed()
                    compose.onNodeWithText(query).assertExists()
                }
                activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                compose.onNodeWithContentDescription(if (english) "Add to lunch" else "Добавить на обед")
                    .performScrollTo().performClick()
                compose.onNodeWithText(search).assertIsDisplayed()
                compose.onNodeWithText(query).assertDoesNotExist()
            }
        }
    }

    @Test
    fun englishCatalogBackReturnsToSettings() = withProfile { store ->
        store.save(profile.copy(language = AppLanguage.ENGLISH), DailyGoal(2100.0, 110.0, 65.0, 220.0, 1800.0))
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            compose.onNodeWithText("Settings").performClick()
            compose.onNodeWithText("Products").performScrollTo().performClick()
            compose.onNodeWithText("Products").assertIsSelected()
            compose.onNodeWithText("Prepared dishes").assertExists()
            compose.onNodeWithText("Search").performTextReplacement("zzzznomatch")
            compose.onNodeWithText("No matches").assertExists()
            compose.onNodeWithText("Create food").assertDoesNotExist()
            activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithText("Products").assertExists()
        }
    }

    @Test
    fun eachPaletteDisplaysDiaryAndHistory() = withProfile { store ->
        for (theme in AppTheme.entries) {
            store.save(profile.copy(theme = theme), DailyGoal(2100.0, 110.0, 65.0, 220.0, 1800.0))
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.onNodeWithTag("calorie-summary").assertExists()
                compose.capturePreview(theme.name)
                compose.onNodeWithTag("navigation-history").performClick()
                compose.onNodeWithTag("history-list").assertExists()
                compose.capturePreview(theme.name + "-history")
            }
        }
    }

    @Test
    fun allThemesCanBeSelectedAndKeepExistingGoals() = withProfile { store ->
        val firstDate = LocalDate.of(2026, 1, 10)
        val firstGoal = DailyGoal(1900.0, 110.0, 65.0, 220.0, null)
        val secondGoal = firstGoal.copy(calories = 2100.0, waterMl = 1800.0)
        store.save(profile, firstGoal, firstDate)
        store.save(profile, secondGoal, firstDate.plusDays(1))

        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            compose.onNodeWithText("Настройки").performClick()
            compose.onNodeWithText("Тема").performClick()
            assertThemeSelected("Светлая")
            compose.onNodeWithText("Тёмная").performScrollTo().performClick()
            assertThemeSelected("Тёмная")
            activity.recreate()
            assertThemeSelected("Тёмная")
            compose.onNodeWithText("Лесная").performScrollTo().performClick()
            assertThemeSelected("Лесная")
        }

        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText("Настройки").performClick()
            compose.onNodeWithText("Тема").performClick()
            assertThemeSelected("Лесная")
            assertEquals(profile.copy(theme = AppTheme.FOREST), store.load()?.profile)
            compose.onNodeWithText("Светлая").performScrollTo().performClick()
            assertThemeSelected("Светлая")
        }
        assertEquals(profile, store.load()?.profile)
        assertEquals(listOf(DatedGoal(firstDate, firstGoal), DatedGoal(firstDate.plusDays(1), secondGoal)), store.load()?.goals)
    }

    @Test
    fun primaryNavigationKeepsTheSamePositionsAndMarksTheCurrentDestination() = withProfile { store ->
        store.save(profile, null)
        ActivityScenario.launch(MainActivity::class.java).use {
            val today = compose.onNodeWithTag("navigation-today")
            val history = compose.onNodeWithTag("navigation-history")
            val settings = compose.onNodeWithTag("navigation-settings")
            today.assertIsSelected()
            val positions = listOf(today, history, settings).map { it.getUnclippedBoundsInRoot().left }
            assertEquals(positions.sortedBy { it.value }, positions)
            settings.performClick().assertIsSelected()
            assertEquals(positions, listOf(today, history, settings).map { it.getUnclippedBoundsInRoot().left })
            compose.onNodeWithText("Вес").performClick()
            compose.onNodeWithText("Записать вес").assertExists()
            compose.onNodeWithText("Назад").performClick()
            settings.assertIsSelected()
            history.performClick().assertIsSelected()
            today.performClick().assertIsSelected()
        }
    }

    @Test
    fun languageCanBeSavedAndRestoredBeforeNutritionGoalsAreSet() = withProfile { store ->
        store.save(profile, null)
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText("Настройки").performClick()
            compose.onNodeWithText("Профиль").performClick()
            compose.onNodeWithText("Изменить параметры").performScrollTo().performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasText("English")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("English").performClick().assertIsSelected()
            compose.onNodeWithText("Save").performClick()
            compose.onNodeWithText("Edit details").assertExists()
        }
        assertEquals(profile.copy(language = AppLanguage.ENGLISH), store.load()?.profile)
        assertEquals(emptyList<DatedGoal>(), store.load()?.goals)

        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithText("Settings").performClick()
            compose.onNodeWithText("Profile").performClick()
            compose.onNodeWithText("Edit details").performScrollTo().performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasText("Русский")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("English").assertIsSelected()
            compose.onNodeWithText("Русский").performClick().assertIsSelected()
            compose.onNodeWithText("Сохранить").performClick()
            compose.onNodeWithText("Изменить параметры").assertExists()
        }
        assertEquals(profile, store.load()?.profile)
    }

    @Test
    fun savingOnlyTheLanguageDoesNotCreateAnotherDatedGoal() = withProfile { store ->
        val date = LocalDate.now().minusDays(7)
        val goal = DailyGoal(1987.35, 101.2345, 65.6789, 222.3333, 1720.0)
        store.save(profile, goal, date)
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithTag("navigation-settings").performClick()
            compose.onNodeWithText("Профиль").performClick()
            compose.onNodeWithText("Изменить параметры").performScrollTo().performClick()
            compose.onNodeWithText("English").performScrollTo().performClick()
            compose.onNodeWithText("Save").performClick()
            compose.onNodeWithText("Edit details").assertExists()
        }
        assertEquals(AppLanguage.ENGLISH, store.load()?.profile?.language)
        assertEquals(listOf(DatedGoal(date, goal)), store.load()?.goals)
    }

    private fun assertThemeSelected(title: String) {
        compose.onNodeWithText(title).performScrollTo().assertIsSelected()
    }

    @Test
    fun setupOpensDiaryAndDoesNotReturnAfterRecreation() = withProfile { store ->
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val preferences = context.getSharedPreferences("profile", 0)
        val original = preferences.getString("welcomeDraft", null)
        try {
            store.saveWelcomeDraft(WelcomeDraft(language = AppLanguage.RUSSIAN, sex = Sex.FEMALE,
                age = "33", height = "174", weight = "73", activity = 1.375, calories = "2051"))
            ActivityScenario.launch(MainActivity::class.java).use { activity ->
                compose.onNodeWithText("Шаг 1 из 4").assertIsDisplayed()
                compose.capturePreview("actual-language")
                compose.onNodeWithText("Далее").performClick()
                compose.onNodeWithText("2051").assertExists()
                compose.capturePreview("actual-goal")
                compose.onNodeWithText("Далее").performClick()
                compose.onNodeWithTag("fluid-details").assertDoesNotExist()
                compose.capturePreview("actual-water")
                compose.onNodeWithText("Пропустить").performClick()
                compose.capturePreview("actual-macros")
                compose.onNodeWithText("Пропустить БЖУ").performClick()
                compose.onNodeWithTag("calorie-summary").assertExists()
                activity.recreate()
                compose.onNodeWithTag("calorie-summary").assertExists()
                compose.onNodeWithText("Шаг 1 из 4").assertDoesNotExist()
                compose.capturePreview("actual-first-day")
                val goal = requireNotNull(store.load()).goals.last().goal
                assertEquals(2051.0, goal.calories, 0.01)
                check(goal.waterMl == null && !goal.hasMacroGoals)
            }
        } finally {
            preferences.edit().putString("welcomeDraft", original).commit()
        }
    }

    @Test
    fun populatedWeekFitsAboveAddEntry() = withProfile { store ->
        val dao = DiaryDatabase.get(InstrumentationRegistry.getInstrumentation().targetContext).diaryDao()
        val today = LocalDate.now()
        store.save(profile.copy(theme = AppTheme.DARK), null)
        val inserted = mutableListOf<Long>()
        try {
            runBlocking {
                val sample = DiaryEntry(date = today.toString(), meal = "breakfast", name = "Каша",
                    amount = 200.0, unit = "г", calories = 464.0, protein = 20.0, fat = 15.0, carbohydrate = 40.0)
                for (offset in 1..6) inserted += dao.insert(sample.copy(
                    date = today.minusDays(offset.toLong()).toString(), calories = 1400.0 + offset * 100))
                for ((meal, kcal) in listOf("breakfast" to 464, "lunch" to 580, "dinner" to 639, "snack" to 194)) {
                    inserted += dao.insert(sample.copy(meal = meal, calories = kcal.toDouble()))
                }
                inserted += dao.insert(sample.copy(meal = "water", name = "Вода", amount = 1800.0,
                    unit = "мл", drinkMl = 1800.0, calories = 0.0, protein = 0.0, fat = 0.0, carbohydrate = 0.0))
            }
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.waitUntil(15000) {
                    runCatching { compose.onNodeWithTag("calorie-days").assertExists() }.isSuccess
                }
                val viewport = compose.onRoot().getUnclippedBoundsInRoot()
                val days = compose.onNodeWithTag("calorie-days")
                // The audit device fits the whole day. Smaller screens scroll above the pinned action.
                if (viewport.bottom - viewport.top < 850.dp || viewport.right - viewport.left < 400.dp) {
                    days.performScrollTo()
                }
                compose.capturePreview("week")
                val chart = days.assertIsDisplayed().getUnclippedBoundsInRoot()
                val action = compose.onNodeWithText("Добавить запись").getUnclippedBoundsInRoot()
                check(chart.bottom <= action.top) { "Week ends at ${chart.bottom}, action starts at ${action.top}" }
                compose.onNodeWithTag("fluid-details").performScrollTo().performClick()
                compose.onNodeWithText("Осталось 200 мл").assertIsDisplayed()
                compose.capturePreview("actual-fluid")
                compose.onNodeWithTag("navigation-history").performClick()
                compose.waitUntil(15000) {
                    compose.onAllNodes(hasText("1877\u00A0ккал")).fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithTag("history-list").performScrollToNode(hasText("80\u00A0г"))
                compose.onNodeWithText("Итоги дня").assertIsDisplayed()
                compose.onNodeWithText("80\u00A0г").assertIsDisplayed()
                compose.capturePreview("actual-history")
            }
        } finally {
            runBlocking { inserted.forEach { dao.delete(it) } }
        }
    }

    @Test
    fun allSettingsDestinationsReturnToCurrentTheme() = withProfile { store ->
        store.save(profile.copy(theme = AppTheme.FOREST), null)
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            compose.onNodeWithText("Настройки").performClick()
            for ((label, value) in listOf("Тема" to "Лесная", "Отчёт" to "XLSX")) {
                val title = compose.onNodeWithText(label, useUnmergedTree = true).getUnclippedBoundsInRoot()
                val detail = compose.onNodeWithText(value, useUnmergedTree = true).getUnclippedBoundsInRoot()
                check(detail.left > title.right && detail.top < title.bottom && detail.bottom > title.top) {
                    "$label at $title, $value at $detail"
                }
            }
            compose.capturePreview("settings")
            for ((link, destination) in listOf(
                "Профиль" to "Профиль", "Вес" to "Вес", "Отчёт" to "Отчёты", "Продукты" to "Поиск",
                "Тема" to "Темы", "Обновления" to "Обновления",
                "Приватность и хранение" to "Приватность и хранение",
                "Источники и лицензии" to "Откуда берутся КБЖУ",
            )) {
                compose.onNodeWithText(link).performScrollTo().performClick()
                if (link != "Тема") compose.onNodeWithText("Лесная").assertDoesNotExist()
                compose.onNodeWithText(destination).assertExists()
                activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                compose.onNodeWithText("Лесная").assertExists()
                compose.onNodeWithText("XLSX").assertExists()
            }
        }
    }

    private fun captureCard(activity: ActivityScenario<MainActivity>, name: String) {
        var hiddenSince = 0L
        compose.waitUntil(5000) {
            var hidden = false
            activity.onActivity {
                hidden = androidx.core.view.ViewCompat.getRootWindowInsets(it.window.decorView)
                    ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == false
            }
            // Visibility changes before the IME has finished sliding off the screen.
            val now = android.os.SystemClock.uptimeMillis()
            if (!hidden) hiddenSince = 0L else if (hiddenSince == 0L) hiddenSince = now
            hidden && now - hiddenSince >= 400
        }
        compose.capturePreview(name)
    }

    private fun withProfile(verify: (ProfileStore) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val preferences = context.getSharedPreferences("profile", 0)
        val previous = preferences.getString("state", null)
        try {
            preferences.edit().remove("state").commit()
            verify(ProfileStore(context))
        } finally {
            preferences.edit().putString("state", previous).commit()
        }
    }
}

internal fun androidx.compose.ui.test.junit4.ComposeTestRule.capturePreview(name: String) {
    if (InstrumentationRegistry.getArguments().getString("themePreview") != "true") return
    waitForIdle()
    val runner = InstrumentationRegistry.getInstrumentation()
    val image = runner.uiAutomation.takeScreenshot()
    runner.targetContext.openFileOutput("preview-$name.png", 0).use {
        image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
    }
    image.recycle()
}
