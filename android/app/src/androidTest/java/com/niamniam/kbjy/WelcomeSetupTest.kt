package com.niamniam.kbjy

import android.content.Context
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.closeSoftKeyboard
import com.niamniam.kbjy.profile.AppLanguage
import com.niamniam.kbjy.profile.DailyGoal
import com.niamniam.kbjy.profile.Profile
import com.niamniam.kbjy.profile.ProfileStore
import com.niamniam.kbjy.profile.WelcomeSetup
import com.niamniam.kbjy.profile.WelcomeDraft
import com.niamniam.kbjy.profile.Sex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class WelcomeSetupTest {
    @get:Rule val compose = createComposeRule()

    @Test fun sexFirstAndSwitchingLanguageKeepSelection() = withDraft(WelcomeDraft()) { store ->
        compose.setContent { WelcomeSetup(store) { _, _ -> error("Incomplete setup") } }
        compose.onNodeWithText("Женский").performClick().assertIsSelected()
        compose.onNodeWithText("Далее").assertIsNotEnabled()
        compose.onNodeWithText("English").performClick().assertIsSelected()
        compose.onNodeWithText("Female").assertIsSelected()
        compose.onNodeWithText("Русский").performClick().assertIsSelected()
        compose.onNodeWithText("English").assertIsNotSelected()
        compose.onNodeWithText("Женский").assertIsSelected()
        compose.onNodeWithText("Далее").assertIsEnabled()
        compose.capturePreview("welcome-language")
    }

    @Test fun estimateIsOptionalAndExplicitWaterGoalSurvivesGoingBack() = withDraft(
        WelcomeDraft(step = 2, language = AppLanguage.RUSSIAN, sex = Sex.MALE,
            age = "30", height = "180", weight = "80", activity = 1.2, calories = "1900")
    ) { store ->
        var saved: DailyGoal? = null
        compose.setContent { WelcomeSetup(store) { _, goal -> saved = goal } }
        compose.onNodeWithText("1900").assertExists()
        compose.capturePreview("welcome-goal")
        val estimate = kotlin.math.round(requireNotNull(store.loadWelcomeDraft().estimatedMaintenance))
        compose.onNodeWithText("Использовать ${formatDecimal(estimate, false)} ккал").performScrollTo().performClick()
        compose.onNodeWithText("Далее").performClick()
        compose.onNodeWithText("Далее").assertIsNotEnabled()
        compose.onNodeWithText("Использовать 2 000 мл").performClick()
        compose.capturePreview("welcome-water")
        compose.onNodeWithText("Далее").performClick()
        compose.onNodeWithText("Назад").performClick()
        compose.onNodeWithText("2000").assertExists()
        compose.onNodeWithText("Далее").performClick()
        compose.onNodeWithText("Проценты").performClick()
        compose.onNodeWithText("Введите три значения, чтобы увидеть сумму.").assertIsDisplayed()
        compose.onNodeWithText("Завершить настройку").assertIsNotEnabled()
        compose.onNodeWithText("Пропустить БЖУ").performClick()
        compose.runOnIdle {
            assertEquals(estimate, requireNotNull(saved).calories, 0.01)
            assertEquals(2000.0, requireNotNull(saved).waterMl)
            assertFalse(requireNotNull(saved).hasMacroGoals)
        }
    }

    private fun withDraft(draft: WelcomeDraft, check: (ProfileStore) -> Unit) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("profile", Context.MODE_PRIVATE)
        val previous = prefs.getString("welcomeDraft", null)
        val store = ProfileStore(context)
        try {
            store.saveWelcomeDraft(draft)
            check(store)
        } finally {
            prefs.edit().putString("welcomeDraft", previous).commit()
        }
    }

    @Test
    fun requiresFirstTwoStepsAndPersistsAnIncompleteSetup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("profile", Context.MODE_PRIVATE)
        val originalDraft = prefs.getString("welcomeDraft", null)
        prefs.edit().remove("welcomeDraft").commit()
        val store = ProfileStore(context)
        var saved: Pair<Profile, DailyGoal>? = null
        try {
            compose.setContent { WelcomeSetup(store) { profile, goal -> saved = profile to goal } }
            compose.onNodeWithText("Далее").assertIsNotEnabled()
            compose.onNodeWithText("English").performClick()
            compose.onNodeWithText("Next").assertIsNotEnabled()
            compose.onNodeWithText("Male").performClick()
            compose.onNodeWithText("Next").assertIsEnabled().performClick()
            compose.onNodeWithText("Next").assertIsNotEnabled()
            for ((label, value) in listOf("Age" to "30", "Height, cm" to "180", "Weight, kg" to "80")) {
                compose.onNodeWithText(label).performScrollTo().performTextInput(value)
            }
            compose.onNodeWithText("Activity level").performScrollTo().performClick()
            compose.onNodeWithText("Sedentary").performClick()
            compose.onNodeWithText("Activity level").assertExists()
            compose.onNodeWithText("Sedentary").assertExists()
            compose.onNodeWithText("Goal, kcal").performScrollTo().performTextInput("2100")
            compose.onNodeWithText("Next").assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick)
            compose.runOnIdle {
                assertEquals(3, ProfileStore(context).loadWelcomeDraft().step)
                assertEquals("2100", ProfileStore(context).loadWelcomeDraft().calories)
                assertNull(saved)
            }
            compose.onNodeWithText("Water and all drinks count.", substring = true).assertExists()
            compose.onNodeWithText("Skip").performClick()
            compose.onNodeWithText("Finish setup").assertIsNotEnabled()
            compose.onNodeWithText("Percent").performScrollTo().performClick()
            val macros = listOf("Protein, %" to "25", "Fat, %" to "30", "Carbohydrates, %" to "35")
            val viewport = compose.onRoot().getUnclippedBoundsInRoot()
            val shortScreen = viewport.bottom - viewport.top < 600.dp
            for ((label, value) in macros) {
                if (shortScreen) closeSoftKeyboard()
                compose.onNodeWithText(label).performScrollTo().assertIsDisplayed().performTextInput(value)
            }
            // Measure all fields at the same scroll offset after focusing the last one.
            val positions = macros.map { (label, _) -> compose.onNodeWithText(label).getUnclippedBoundsInRoot() }
            // Three 92 dp fields, two 6 dp gaps and 20 dp outer padding on each side.
            if (viewport.right - viewport.left >= 328.dp) {
                assertEquals(1, positions.map { it.top }.distinct().size)
                for ((label, _) in macros) compose.onNodeWithText(label).assertIsDisplayed()
            }
            positions.zipWithNext().forEach { (first, next) ->
                check((first.top == next.top && first.right <= next.left) || first.bottom <= next.top) {
                    "Overlapping or reordered macro fields: $positions"
                }
            }
            compose.onNodeWithText("Total 90%. Add 10 percentage points.").assertIsDisplayed()
            compose.capturePreview("macro")
            compose.onNodeWithText("Finish setup").assertIsNotEnabled()
            compose.onNodeWithText("Carbohydrates, %").performTextReplacement("45")
            compose.onNodeWithText("Total 100%").assertIsDisplayed()
            compose.onNodeWithText("Finish setup").assertIsEnabled()
            compose.onNodeWithText("Carbohydrates, %").performTextReplacement("55")
            compose.onNodeWithText("Total 110%. Reduce by 10 percentage points.").assertIsDisplayed()
            compose.onNodeWithText("Finish setup").assertIsNotEnabled()
            if (shortScreen) closeSoftKeyboard()
            compose.onNodeWithText("Grams").performScrollTo().performClick()
            compose.onNodeWithText("Protein, g").performScrollTo().performTextInput("-5")
            compose.onNodeWithText("Enter zero or a positive number.").assertExists()
            compose.onNodeWithText("Skip macros").performClick()
            compose.runOnIdle {
                val (profile, goal) = requireNotNull(saved)
                assertEquals(AppLanguage.ENGLISH, profile.language)
                assertEquals(2100.0, goal.calories, 0.01)
                assertNull(goal.waterMl)
                assertFalse(goal.hasMacroGoals)
            }
        } finally {
            prefs.edit().putString("welcomeDraft", originalDraft).commit()
        }
    }
}
