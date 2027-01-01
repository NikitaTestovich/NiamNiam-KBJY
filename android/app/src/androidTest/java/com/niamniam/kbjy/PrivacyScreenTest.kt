package com.niamniam.kbjy

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.niamniam.kbjy.privacy.*
import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PrivacyScreenTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val temp = TemporaryFolder(ApplicationProvider.getApplicationContext<Context>().cacheDir)

    private fun old(path: String) = File(temp.root, path).apply {
        parentFile!!.mkdirs()
        writeText("12345")
        assertTrue(setLastModified(1_600_000_000_000L))
    }

    @Test fun clearOneCategoryThenAllAndMeasureAgain() {
        val camera = old("camera/capture.jpg")
        val apk = old("updates/update-83.apk")
        val userFile = old("camera/diary.xlsx")
        val cache = TemporaryFiles(temp.root)
        compose.setContent { PrivacyScreen(english = false, onBack = {}, cache = cache) }
        compose.onNodeWithText("Google ML Kit", substring = true).performScrollTo().assertIsDisplayed()
        val single = compose.onNodeWithTag("clear-CAMERA")
        compose.waitUntil(10000) { compose.onAllNodes(hasTestTag("clear-CAMERA") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        single.performScrollTo().performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithText("Освобождено 5 Б", substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertFalse(camera.exists())
        assertTrue(apk.exists())
        compose.onNodeWithText("Освобождено 5 Б", substring = true).assertExists()
        single.assertIsNotEnabled()
        compose.onNodeWithText("Очистить доступные файлы").performScrollTo().performClick()
        compose.waitUntil(5000) { compose.onAllNodes(hasTestTag("cache-total") and hasText("0 Б", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        assertFalse(apk.exists())
        compose.onNodeWithText("Очистить доступные файлы").assertIsNotEnabled()
        compose.onNodeWithTag("cache-total").assertTextContains("0 Б", substring = true)
        assertEquals("12345", userFile.readText())
    }

    @Test fun recentFilesAreVisibleButUnavailable() {
        val file = old("updates/update-87.apk")
        assertTrue(file.setLastModified(System.currentTimeMillis()))
        val cache = TemporaryFiles(temp.root)
        compose.setContent { PrivacyScreen(true, {}, cache) }
        compose.waitUntil(5000) { compose.onAllNodesWithText("5 B", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("clear-UPDATES").assertIsNotEnabled()
        compose.onNodeWithText("Clear available files").assertIsNotEnabled()
        assertTrue(file.exists())
    }

    @Test fun neverFollowDirectoryOrFileLinks() {
        val cache = temp.newFolder("isolated")
        val external = old("outside/capture.jpg")
        val camera = File(cache, "camera")
        Files.createSymbolicLink(camera.toPath(), external.parentFile!!.toPath())
        val update = File(cache, "updates/update-5.apk")
        update.parentFile!!.mkdirs()
        Files.createSymbolicLink(update.toPath(), external.toPath())
        val report = File(cache, "shared-reports/share-1")
        report.parentFile!!.mkdirs()
        Files.createSymbolicLink(report.toPath(), external.parentFile!!.toPath())
        try {
            val files = TemporaryFiles(cache)
            assertEquals(0L, files.inspect().sumOf { it.bytes })
            assertEquals(0L, files.clear().bytesFreed)
            assertEquals("12345", external.readText())
            assertTrue(Files.isSymbolicLink(update.toPath()))
        } finally {
            listOf(camera, update, report).forEach { Files.deleteIfExists(it.toPath()) }
        }
    }
}
