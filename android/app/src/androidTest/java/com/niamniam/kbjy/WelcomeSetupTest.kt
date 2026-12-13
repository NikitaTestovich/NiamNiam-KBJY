package com.niamniam.kbjy

import android.content.Context
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.niamniam.kbjy.profile.AppLanguage
import com.niamniam.kbjy.profile.DailyGoal
import com.niamniam.kbjy.profile.Profile
import com.niamniam.kbjy.profile.ProfileStore
import com.niamniam.kbjy.profile.WelcomeSetup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class WelcomeSetupTest {
    @get:Rule val compose = createComposeRule()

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
            compose.onNodeWithText("Next").assertIsEnabled().performClick()
            compose.runOnIdle {
                assertEquals(3, ProfileStore(context).loadWelcomeDraft().step)
                assertEquals("2100", ProfileStore(context).loadWelcomeDraft().calories)
                assertNull(saved)
            }
            compose.onNodeWithText("Skip").performClick()
            compose.onNodeWithText("Finish setup").assertIsNotEnabled()
            compose.onNodeWithText("Protein, g").performScrollTo().performTextInput("-5")
            compose.onNodeWithText("Enter zero or a positive number.").assertExists()
            compose.onNodeWithText("Skip").performClick()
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
