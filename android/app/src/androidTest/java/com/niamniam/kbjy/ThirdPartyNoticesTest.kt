package com.niamniam.kbjy

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.niamniam.kbjy.profile.AppLanguage
import com.niamniam.kbjy.profile.AppTheme
import com.niamniam.kbjy.profile.DailyGoal
import com.niamniam.kbjy.profile.Profile
import com.niamniam.kbjy.profile.ProfileStore
import com.niamniam.kbjy.profile.Sex
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ThirdPartyNoticesTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    fun settingsOpenBundledNoticesAndBackReturnsThroughBothScreens() {
        withProfile(AppLanguage.RUSSIAN) { activity ->
            compose.onNodeWithText("Настройки").performClick()
            compose.onNodeWithText("Источники и лицензии").performScrollTo().performClick()
            compose.onNodeWithText("Выход готовых блюд и источники рецептур").assertDoesNotExist()
            compose.onNodeWithText("Об источниках и компонентах").performClick()
            waitForNoticeText("FNDDS 2021")
            activity.recreate()
            compose.onNodeWithText("Об источниках и компонентах").assertExists()
            activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithText("Источники и лицензии").assertExists()
            compose.onNodeWithText("Назад").performClick()
            compose.onNodeWithText("Источники и лицензии").assertExists()
        }
    }

    @Test
    fun englishSettingsOpenAnOriginalLicenseText() {
        withProfile(AppLanguage.ENGLISH) {
            compose.onNodeWithText("Settings").performClick()
            compose.onNodeWithText("Sources and licenses").performScrollTo().performClick()
            compose.onNodeWithText("Leptonica 1.85.0").performClick()
            waitForNoticeText("Copyright (C) 2001-2020 Leptonica")
        }
    }

    @Test
    fun opensOriginalDependencyNotices() {
        withProfile(AppLanguage.ENGLISH) { activity ->
            compose.onNodeWithText("Settings").performClick()
            compose.onNodeWithText("Sources and licenses").performScrollTo().performClick()
            for ((title, content) in listOf(
                "libyuv · BSD-3-Clause" to "Copyright 2011 The LibYuv Project Authors",
                "Checker Framework 3.43.0 · MIT" to "Checker Framework qualifiers",
                "Jakarta Inject 2.0.1 · NOTICE" to "Notices for Eclipse Jakarta Dependency Injection",
            )) {
                compose.onNode(hasScrollAction()).performScrollToNode(hasText(title))
                compose.onNodeWithText(title).performClick()
                waitForNoticeText(content)
                activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            }
        }
    }

    @Test
    fun opensGoogleDependencyNoticesFromTheBundledList() {
        withProfile(AppLanguage.ENGLISH) {
            compose.onNodeWithText("Settings").performClick()
            compose.onNodeWithText("Sources and licenses").performScrollTo().performClick()
            val title = "Google SDK open-source notices"
            compose.onNode(hasScrollAction()).performScrollToNode(hasText(title))
            compose.onNodeWithText(title).performClick()
            waitForNoticeText("Abseil")
        }
    }

    private fun waitForNoticeText(text: String) {
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun withProfile(language: AppLanguage, verify: (ActivityScenario<MainActivity>) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("profile", 0)
        val previous = prefs.getString("state", null)
        try {
            ProfileStore(context).save(
                Profile(Sex.FEMALE, 33, 174.0, 73.0, 1.375, language, AppTheme.LIGHT),
                DailyGoal(1950.0, 110.0, 67.0, 227.0, null),
            )
            ActivityScenario.launch(MainActivity::class.java).use(verify)
        } finally {
            prefs.edit().putString("state", previous).commit()
        }
    }
}

class LegacyCatalogNoticeTest {
    @get:Rule val compose = androidx.compose.ui.test.junit4.createComposeRule()

    @Test fun omitsOldSourcesAndLicensesFromEveryInstallation() {
        compose.setContent { ThirdPartyNoticesScreen(english = true) {} }
        val files = InstrumentationRegistry.getInstrumentation().targetContext.assets.list("licenses")!!.toSet()
        assertTrue(files.intersect(setOf("legacy-catalog.txt", "ODbL-1.0.txt", "DbCL-1.0.txt")).isEmpty())
        compose.onNodeWithText("Open Database License 1.0").assertDoesNotExist()
        compose.onNodeWithText("Database Contents License 1.0").assertDoesNotExist()
        assertTrue("recipe-yields.txt" !in files)
        compose.onNodeWithText("Cooked weights and recipe sources").assertDoesNotExist()
        compose.onNodeWithText("Earlier catalog sources").assertDoesNotExist()
        compose.onNodeWithText("Apache License 2.0").assertExists()
    }

    @Test
    fun wrapsLicenseProseAtTheScreenWidthAndKeepsSectionsSeparate() {
        compose.setContent { ThirdPartyNoticesScreen(english = true) {} }
        compose.onNodeWithText("Apache License 2.0").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText("Version 2.0, January 2004", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        val document = compose.onNode(hasScrollAction())
        val prose = hasText("2. Grant of Copyright License.", substring = true)
        val nextSection = hasText("3. Grant of Patent License.", substring = true)
        document.performScrollToNode(prose)
        compose.onNode(prose).assertIsDisplayed()
        document.performScrollToNode(nextSection)
        compose.onNode(nextSection).assertIsDisplayed()
    }
}
