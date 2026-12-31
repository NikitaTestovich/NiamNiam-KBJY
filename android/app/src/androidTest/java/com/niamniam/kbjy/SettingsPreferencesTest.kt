package com.niamniam.kbjy

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SettingsPreferencesTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val profile = Profile(Sex.FEMALE, 33, 174.0, 73.0, 1.375, AppLanguage.RUSSIAN, AppTheme.LIGHT)

    @Test
    fun settingsBrowseCatalogWithoutMealAndReturnToSearchAfterRecreation() = withProfile { store ->
        store.save(profile, DailyGoal(2100.0, 110.0, 65.0, 220.0, 1800.0))
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            compose.onNodeWithText("Настройки").performClick()
            compose.onNodeWithText("Продукты").performScrollTo().performClick()
            compose.onNodeWithText("Каталог продуктов").assertExists()
            compose.onNodeWithText("Добавить в дневник").assertDoesNotExist()
            compose.onNodeWithTag("food-tools").assertDoesNotExist()
            compose.onNodeWithText("Готовые блюда").performClick()
            compose.onNodeWithText("Поиск").performTextReplacement("бефстроганов")
            val name = hasText("Бефстроганов из говядины", substring = true)
            compose.waitUntil(10_000) { compose.onAllNodes(name).fetchSemanticsNodes().isNotEmpty() }
            compose.onAllNodes(name)[0].performClick()
            compose.onNodeWithText("Пищевая ценность на 100 г").assertExists()
            activity.recreate()
            compose.onNodeWithText("Пищевая ценность на 100 г").assertExists()
            activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithText("бефстроганов").assertExists()
            compose.onNodeWithText("Поиск").performTextReplacement("")
            compose.onNodeWithText("Готовые блюда").assertIsSelected()
            compose.onNodeWithText("Назад").performClick()
            compose.onNodeWithText("Поиск продуктов и готовых блюд").assertExists()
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
            compose.onNodeWithText("Search foods and prepared dishes").assertExists()
        }
    }

    @Test
    fun eachPaletteDisplaysDiaryAndHistory() = withProfile { store ->
        for (theme in AppTheme.entries) {
            store.save(profile.copy(theme = theme), DailyGoal(2100.0, 110.0, 65.0, 220.0, 1800.0))
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.onNodeWithTag("calorie-summary").assertExists()
                capturePreview(theme.name)
                compose.onNodeWithTag("navigation-history").performClick()
                compose.onNodeWithTag("history-list").assertExists()
                capturePreview(theme.name + "-history")
            }
        }
    }

    private fun capturePreview(name: String) {
        if (InstrumentationRegistry.getArguments().getString("themePreview") != "true") return
        compose.waitForIdle()
        val runner = InstrumentationRegistry.getInstrumentation()
        val image = runner.uiAutomation.takeScreenshot()
        runner.targetContext.openFileOutput("preview-$name.png", 0).use {
            image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        image.recycle()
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
