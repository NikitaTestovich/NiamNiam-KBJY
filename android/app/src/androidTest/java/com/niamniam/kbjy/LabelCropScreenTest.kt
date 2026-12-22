package com.niamniam.kbjy

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.niamniam.kbjy.profile.AppTheme
import com.niamniam.kbjy.profile.NiamNiamTheme
import com.niamniam.kbjy.scanner.*
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class LabelCropScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val photo = File(context.cacheDir, "camera/capture.jpg")

    private fun fixture(file: File, name: String = "nutrition-ru.png") {
        instrumentation.context.assets.open("ocr/$name").use { input ->
            file.outputStream().use { input.copyTo(it) }
        }
    }

    private fun waitFor(text: String) {
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun click(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("cropScreenshots") != "true") return
        check(context.packageName == "com.niamniam.kbjy.regression073")
        val bitmap = compose.onNodeWithTag("test-page").captureToImage().asAndroidBitmap()
        context.openFileOutput("crop-$name.png", 0).use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    @Test fun dragRotateRestoreAndResetOnCompactScreen() {
        val file = File.createTempFile("crop-preview", ".png", context.cacheDir)
        val restore = StateRestorationTester(compose)
        val theme = mutableStateOf(AppTheme.LIGHT)
        val en = mutableStateOf(false)
        try {
            fixture(file)
            restore.setContent {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 1.3f)) {
                    NiamNiamTheme(theme.value) {
                        Surface(Modifier.width(320.dp).height(640.dp).testTag("test-page")) {
                            LabelCropScreen(file, LabelFrame(), en.value,
                                { _, _ -> error("Unexpected OCR") }, {}, {}, { error("Could not read fixture") })
                        }
                    }
                }
            }
            waitFor("Распознать")
            fun corner(i: Int) = compose.onNodeWithTag("crop-handle-$i")
            fun position(i: Int) = corner(i).fetchSemanticsNode().config[SemanticsProperties.StateDescription]
            assertEquals("0%, 0%", position(0))
            corner(0).performTouchInput { swipe(center, center + Offset(96f, 64f), 400) }
            val moved = position(0)
            assertTrue("Expected a visible drag, got $moved", moved.substringBefore('%').toInt() >= 7)
            for (mode in AppTheme.entries) {
                compose.runOnIdle { theme.value = mode; en.value = mode == AppTheme.DARK }
                compose.onNodeWithText(if (en.value) "Recognize" else "Распознать").assertIsDisplayed()
                capture(mode.name)
            }
            compose.runOnIdle { en.value = false }
            click("Повернуть 90°")
            waitFor("Распознать")
            val rotated = position(1)
            assertNotEquals("100%, 0%", rotated)
            restore.emulateSavedInstanceStateRestore()
            waitFor("Распознать")
            assertEquals(rotated, position(1))
            click("Весь снимок")
            assertEquals("100%, 0%", position(1))
            compose.onNodeWithText("Ввести вручную").performScrollTo().assertIsDisplayed()
        } finally { file.delete() }
    }

    @Test fun retakeUsesSecondPhotoAndManualExitDeletesTheFile() {
        var captures = 0
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != MediaStore.ACTION_IMAGE_CAPTURE) return null
                fixture(photo, if (++captures == 1) "nutrition-ru.png" else "nutrition-drink-ru.png")
                return Instrumentation.ActivityResult(Activity.RESULT_OK, null)
            }
        }
        instrumentation.addMonitor(monitor)
        var returned = false
        var reading: ParsedLabel? = null
        val showReview = mutableStateOf(false)
        try {
            compose.setContent {
                val session = rememberLabelPhotoSession(compose.activity)
                NiamNiamTheme(AppTheme.LIGHT) {
                    Surface(Modifier.width(320.dp).height(640.dp).testTag("test-page")) {
                        if (showReview.value) {
                            ManualFoodScreen(onSave = {}, recognized = reading, labelPreview = {
                                LabelReviewPhoto(session, false) { showReview.value = false }
                            })
                        } else {
                            LabelCaptureScreen(session, false) { result, failed ->
                                assertFalse(failed)
                                if (result?.basis != null) {
                                    reading = result
                                    showReview.value = true
                                } else {
                                    returned = true
                                }
                            }
                        }
                    }
                }
            }
            compose.onNodeWithText("Открыть камеру").performClick()
            waitFor("Распознать")
            click("Переснять")
            compose.waitUntil(10_000) { captures == 2 }
            waitFor("Распознать")
            compose.onNodeWithText("Распознать").performClick()
            compose.waitUntil(30_000) { compose.onAllNodesWithText("Изменить область").fetchSemanticsNodes().isNotEmpty() }
            assertEquals(LabelBasis.PER_100_MILLILITERS, reading?.basis)
            assertTrue(photo.isFile)
            compose.onNodeWithContentDescription("Фрагмент этикетки").performScrollTo().assertIsDisplayed()
            capture("review")
            click("Изменить область")
            waitFor("Распознать")
            click("Ввести вручную")
            compose.runOnIdle { assertTrue(returned); assertFalse(photo.exists()) }
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }

    @Test fun glareWarningDoesNotPreventRecognitionOrRetake() {
        val file = File.createTempFile("overexposed", ".jpg", context.cacheDir)
        try {
            val bitmap = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.WHITE)
            file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            bitmap.recycle()
            compose.setContent {
                LabelCropScreen(file, LabelFrame(), false, { _, _ -> }, {}, {}, { error("Bad photo") })
            }
            waitFor("Снимок засвечен. Наклоните упаковку и переснимите без бликов.")
            compose.onNodeWithText("Распознать").assertIsEnabled()
            compose.onNodeWithText("Переснять").performScrollTo().assertIsEnabled()
        } finally { file.delete() }
    }

    @Test fun unreadablePhotoReleasesCameraAndShowsNoResult() {
        photo.parentFile?.mkdirs()
        photo.writeText("interrupted image")
        val finished = mutableStateOf(false)
        compose.setContent {
            val session = rememberLabelPhotoSession(compose.activity)
            LaunchedEffect(Unit) { session.captured = true }
            if (!finished.value) LabelCaptureScreen(session, true) { label, failed ->
                assertTrue(failed)
                assertNull(label?.calories)
                finished.value = true
            }
        }
        compose.waitUntil(5_000) { finished.value }
        assertFalse(photo.exists())
    }

    @Test fun backFromCropReleasesTheOriginal() {
        photo.parentFile?.mkdirs()
        fixture(photo)
        val finished = mutableStateOf(false)
        compose.setContent {
            val session = rememberLabelPhotoSession(compose.activity)
            LaunchedEffect(Unit) { session.captured = true }
            if (!finished.value) LabelCaptureScreen(session, true) { label, failed ->
                assertFalse(failed)
                assertNull(label)
                finished.value = true
            }
        }
        waitFor("Recognize")
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntil(5_000) { finished.value }
        assertFalse(photo.exists())
    }
}
