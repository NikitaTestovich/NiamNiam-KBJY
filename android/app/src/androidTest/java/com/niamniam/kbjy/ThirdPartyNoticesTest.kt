package com.niamniam.kbjy

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollToIndex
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
            compose.onNodeWithText("Apache License 2.0").assertDoesNotExist()
            compose.onNodeWithText("Лицензии и уведомления").assertExists()
            compose.onNodeWithText("Откуда берутся КБЖУ").performClick()
            compose.onNodeWithText("Об источниках и компонентах").performClick()
            waitForNoticeText("FNDDS 2021")
            activity.recreate()
            compose.onNodeWithText("Об источниках и компонентах").assertExists()
            activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithText("Откуда берутся КБЖУ").assertExists()
            compose.onNodeWithText("Назад").performClick()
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
            compose.onNodeWithText("Licenses and notices").performClick()
            compose.onNodeWithText("Camera and recognition").performClick()
            compose.onNodeWithText("Leptonica 1.85.0").performClick()
            waitForNoticeText("Copyright (C) 2001-2020 Leptonica")
        }
    }

    @Test
    fun opensOriginalDependencyNotices() {
        withProfile(AppLanguage.ENGLISH) { activity ->
            compose.onNodeWithText("Settings").performClick()
            compose.onNodeWithText("Sources and licenses").performScrollTo().performClick()
            compose.onNodeWithText("Licenses and notices").performClick()
            compose.onNodeWithText("Camera and recognition").performClick()
            for ((title, content) in listOf(
                "libjpeg 9f" to "Independent JPEG Group's JPEG software",
                "libpng 1.6.59" to "COPYRIGHT NOTICE, DISCLAIMER, and LICENSE",
                "libyuv · BSD-3-Clause" to "Copyright 2011 The LibYuv Project Authors",
                "Apache License 2.0" to "Version 2.0, January 2004",
                "Checker Framework 3.43.0 · MIT" to "Checker Framework qualifiers",
                "Jakarta Inject 2.0.1 · NOTICE" to "Notices for Eclipse Jakarta Dependency Injection",
            )) {
                if (title == "Apache License 2.0") {
                    compose.onNode(hasScrollAction()).performScrollToNode(hasText("App and libraries"))
                    compose.onNodeWithText("App and libraries").performClick()
                    compose.onNodeWithText("libjpeg 9f").assertDoesNotExist()
                    compose.capturePreview("licenses")
                }
                compose.onNode(hasScrollAction()).performScrollToNode(hasText(title))
                compose.onNodeWithText(title).performClick()
                waitForNoticeText(content)
                activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            }
        }
    }

    @Test
    fun opensGoogleDependencyNoticesFromTheBundledList() {
        withProfile(AppLanguage.ENGLISH) { activity ->
            compose.onNodeWithText("Settings").performClick()
            compose.onNodeWithText("Sources and licenses").performScrollTo().performClick()
            compose.onNodeWithText("Licenses and notices").performClick()
            compose.onNodeWithText("Google components").performClick()
            val title = "Google SDK open-source notices"
            compose.onNode(hasScrollAction()).performScrollToNode(hasText(title))
            compose.onNodeWithText(title).performClick()
            waitForNoticeText("Abseil")
            compose.onNode(hasScrollAction()).performScrollToIndex(10)
            activity.recreate()
            compose.onNodeWithText(title).assertIsDisplayed()
            compose.onNodeWithText("Back").performClick()
            compose.onNode(hasScrollAction()).performScrollToNode(hasText(title))
            compose.onNodeWithText(title).assertIsDisplayed()
            activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithText("Licenses and notices").assertIsDisplayed()
            compose.onNodeWithText("Back").performClick()
            compose.onNodeWithText("Sources and licenses").assertExists()
        }
    }

    private fun waitForNoticeText(text: String) {
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun licenseGroupsAndLongDocumentInBothLanguagesAndAllThemes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val paragraphs = context.assets.open("licenses/Google-SDK-notices.txt").bufferedReader().use {
            it.readText().split(Regex("\\r?\\n[ \\t]*\\r?\\n")).filter(String::isNotBlank)
        }
        val middle = paragraphs.indexOfFirst { "Developed at SunSoft" in it }
        assertTrue(middle in paragraphs.size / 3..2 * paragraphs.size / 3)
        assertTrue(paragraphs.last().trimEnd().endsWith("OTHER DEALINGS IN THE SOFTWARE."))
        for (language in AppLanguage.entries) for (theme in AppTheme.entries) {
            withProfile(language, theme) {
                val english = language == AppLanguage.ENGLISH
                fun label(ru: String, en: String) = if (english) en else ru
                compose.onNodeWithText(label("Настройки", "Settings")).performClick()
                compose.onNodeWithText(label("Источники и лицензии", "Sources and licenses")).performScrollTo().performClick()
                compose.onNodeWithText(label("Откуда берутся КБЖУ", "Where nutrition values come from")).assertIsDisplayed()
                compose.onNodeWithText(label("Лицензии и уведомления", "Licenses and notices")).performClick()
                val groups = listOf(
                    label("Приложение и библиотеки", "App and libraries") to "Apache License 2.0",
                    label("Камера и распознавание", "Camera and recognition") to "Leptonica 1.85.0",
                    label("Компоненты Google", "Google components") to
                        label("Лицензии компонентов Google SDK", "Google SDK open-source notices"),
                )
                val counts = if (english) listOf("3 documents", "4 documents", "1 document")
                    else listOf("3 документа", "4 документа", "1 документ")
                for (count in counts) compose.onNodeWithText(count).assertIsDisplayed()
                compose.capturePreview("groups-$language-$theme")
                for ((name, title) in groups) {
                    val group = compose.onNodeWithText(name)
                    val collapsed = hasStateDescription(label("Свёрнуто", "Collapsed"))
                    group.assert(collapsed).performClick()
                    group.assert(hasStateDescription(label("Развёрнуто", "Expanded")))
                    compose.onNodeWithText(title).assertIsDisplayed()
                    group.performClick()
                    group.assert(collapsed)
                    compose.onNodeWithText(title).assertDoesNotExist()
                }
                compose.onNodeWithText(groups.last().first).performClick()
                compose.onNodeWithText(groups.last().second).performClick()
                waitForNoticeText("Open-source notices supplied with Google SDK artifacts")
                val list = compose.onNode(hasScrollAction())
                list.performScrollToIndex(middle)
                compose.onNodeWithText("Developed at SunSoft", substring = true).assertIsDisplayed()
                list.performScrollToIndex(paragraphs.lastIndex)
                compose.onNodeWithText("OTHER DEALINGS IN THE SOFTWARE.", substring = true).assertIsDisplayed()
                compose.capturePreview("end-$language-$theme")
            }
        }
    }

    private fun withProfile(language: AppLanguage, theme: AppTheme = AppTheme.LIGHT, verify: (ActivityScenario<MainActivity>) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("profile", 0)
        val previous = prefs.getString("state", null)
        try {
            ProfileStore(context).save(
                Profile(Sex.FEMALE, 33, 174.0, 73.0, 1.375, language, theme),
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
        compose.onNodeWithText("Licenses and notices").performClick()
        compose.onNodeWithText("App and libraries").performClick()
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
        compose.onNodeWithText("Licenses and notices").performClick()
        compose.onNodeWithText("App and libraries").performClick()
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
