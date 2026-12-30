package com.niamniam.kbjy

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.provider.MediaStore
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.isEnabled
import androidx.test.platform.app.InstrumentationRegistry
import com.niamniam.kbjy.scanner.CaptureScreen
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class CaptureScreenTest {
    @Test fun sharperJpegWinsAndSurvivesInvalidCandidate() {
        val dir = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val first = java.io.File.createTempFile("first", ".jpg", dir)
        val other = java.io.File.createTempFile("other", ".jpg", dir)
        val image = android.graphics.Bitmap.createBitmap(256, 256, android.graphics.Bitmap.Config.ARGB_8888)
        fun save(file: java.io.File) = file.outputStream().use {
            check(image.compress(android.graphics.Bitmap.CompressFormat.JPEG, 95, it))
        }
        try {
            image.eraseColor(android.graphics.Color.WHITE)
            save(first)
            val blank = first.readBytes()
            val canvas = android.graphics.Canvas(image)
            val paint = android.graphics.Paint().apply { textSize = 32f }
            canvas.drawText("100 g  250 kcal", 10f, 130f, paint)
            save(other)
            val sharp = other.readBytes()
            for (bytes in listOf(sharp, blank, byteArrayOf(1))) {
                other.writeBytes(bytes)
                com.niamniam.kbjy.scanner.keepSharperPhoto(first, other)
                assertTrue(first.readBytes().contentEquals(sharp))
            }
        } finally {
            image.recycle()
            first.delete()
            other.delete()
        }
    }
    @get:Rule val compose = createComposeRule()

    @Test
    fun cameraAccessFailureCanBeRetriedOrFollowedByManualEntry() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val photo = java.io.File(instrumentation.targetContext.cacheDir, "camera/capture.jpg")
        var attempts = 0
        var manualEntry = false
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action == "android.content.pm.action.REQUEST_PERMISSIONS") {
                    return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
                }
                if (intent.action != MediaStore.ACTION_IMAGE_CAPTURE) return null
                if (++attempts == 1) throw SecurityException("Test camera access denied")
                photo.writeText("interrupted photo")
                return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            }
        }
        instrumentation.addMonitor(monitor)
        try {
            compose.setContent {
                CaptureScreen(
                    english = true,
                    onImageCaptured = { error("The cancelled camera should not return an image") },
                    onManualEntry = { manualEntry = true },
                )
            }
            compose.onNodeWithText("Open camera").performClick()
            val denied = "Could not access the camera. Enter the details manually."
            compose.waitUntil(5000) { compose.onAllNodesWithText(denied).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Open camera").performClick()
            val cancelled = "No photo was captured. Try again or enter the details manually."
            compose.waitUntil(5_000) { compose.onAllNodesWithText(cancelled).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(denied).assertDoesNotExist()
            assertTrue(!photo.exists())
            compose.onNodeWithText("Enter manually").performClick()
            compose.runOnIdle { assertTrue(manualEntry) }
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }
    @Test fun galleryCancelThenChoosePreservesSourceAndCleansCodeCopy() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val directory = java.io.File(context.cacheDir, "camera").apply { mkdirs() }
        val source = java.io.File.createTempFile("source", ".png", directory)
        val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", source)
        val width = java.util.concurrent.atomic.AtomicInteger()
        var attempts = 0
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != MediaStore.ACTION_PICK_IMAGES && intent.action != Intent.ACTION_OPEN_DOCUMENT) return null
                if (++attempts == 1) return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
                return Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(uri))
            }
        }
        instrumentation.addMonitor(monitor)
        try {
            source.outputStream().use {
                android.graphics.Bitmap.createBitmap(320, 240, android.graphics.Bitmap.Config.ARGB_8888)
                    .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
            val original = source.readBytes()
            compose.setContent {
                CaptureScreen(forBarcode = true, onManualEntry = {}, onImageCaptured = {
                    width.set(it.width)
                    it.recycle()
                })
            }
            compose.onNodeWithText("Выбрать фото").performClick()
            compose.runOnIdle { assertTrue(attempts == 1 && width.get() == 0) }
            compose.onNodeWithText("Выбрать фото").performClick()
            compose.waitUntil(5000) { width.get() == 320 && !directory.resolve("capture.jpg").exists() }
            org.junit.Assert.assertArrayEquals(original, source.readBytes())
        } finally {
            instrumentation.removeMonitor(monitor)
            source.delete()
        }
    }
    @DemoDataCommand
    @Test fun liveLabelCameraCanCaptureAndRelease() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName == "com.niamniam.kbjy.gallerytest")
        val photo = java.io.File(context.cacheDir, "camera/capture.jpg")
        val session = com.niamniam.kbjy.scanner.LabelPhotoSession(photo)
        try {
            compose.setContent {
                if (!session.captured) CaptureScreen(english = true, onManualEntry = {},
                    onLabelCaptured = { session.captured = true })
            }
            compose.onNodeWithText("Live camera").performScrollTo().performClick()
            compose.waitUntil(15000) {
                compose.onAllNodesWithText("Take photo").fetchSemanticsNodes().any { isEnabled().matches(it) }
            }
            compose.onNodeWithText("Take photo").performClick()
            compose.waitUntil(20000) { session.captured }
            assertTrue(!java.io.File(photo.parentFile, "candidate.jpg").exists())
            val bitmap = requireNotNull(com.niamniam.kbjy.scanner.decodePhoto(photo))
            assertTrue(bitmap.width > 100)
            bitmap.recycle()
        } finally {
            compose.runOnIdle { session.discard() }
        }
        assertTrue(!photo.exists())
    }

    @DemoDataCommand
    @Test fun liveCodePreviewReturnsToGallery() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName == "com.niamniam.kbjy.gallerytest")
        compose.setContent {
            CaptureScreen(english = true, forBarcode = true, onManualEntry = {}, onLiveCode = {}, onImageCaptured = {})
        }
        compose.onNodeWithText("Live camera").performScrollTo().performClick()
        compose.waitUntil(15000) { compose.onAllNodesWithText("Other ways to enter").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Other ways to enter").performClick()
        compose.onNodeWithText("Choose photo").assertExists()
    }
}
