package com.niamniam.kbjy

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.niamniam.kbjy.privacy.TemporaryFiles
import com.niamniam.kbjy.scanner.CaptureScreen
import com.niamniam.kbjy.scanner.GalleryImport
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class GalleryImportTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val photo = File(instrumentation.targetContext.cacheDir, "camera/capture.jpg")
    private val bytes = instrumentation.context.assets.open("ocr/nutrition-drink-ru.png").use { it.readBytes() }
    private val started = CountDownLatch(1)
    private val resume = CountDownLatch(1)
    private val closed = CountDownLatch(1)
    private val opens = AtomicInteger()
    private val deliveries = AtomicInteger()

    private fun attach(label: Boolean) {
        compose.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                if (label) CaptureScreen(onManualEntry = {}, onLabelCaptured = { deliveries.incrementAndGet() })
                else CaptureScreen(onManualEntry = {}, forBarcode = true, english = true, onImageCaptured = {
                    it.recycle()
                    deliveries.incrementAndGet()
                })
            }
        }
        compose.waitForIdle()
    }

    private fun begin() {
        compose.activityRule.scenario.onActivity {
            val model = ViewModelProvider(it)[GalleryImport::class.java]
            assertTrue(model.start(photo) {
                opens.incrementAndGet()
                object : ByteArrayInputStream(bytes) {
                    override fun close() {
                        super.close()
                        closed.countDown()
                    }

                    override fun read(dst: ByteArray, offset: Int, length: Int): Int {
                        if (pos == 64) {
                            started.countDown()
                            check(resume.await(30, TimeUnit.SECONDS))
                        }
                        return super.read(dst, offset, if (pos == 0) 64 else length)
                    }
                }
            })
            assertFalse(model.start(photo) { error("Duplicate import") })
        }
        assertTrue(started.await(10, TimeUnit.SECONDS))
        assertEquals(64L, photo.length())
    }

    private fun waitFor(text: String) = compose.waitUntil(10_000) {
        compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    @Test fun labelContinuesFromOpenStreamAfterRecreation() {
        try {
            attach(true)
            begin()
            waitFor("Загружаем фото…")
            compose.activityRule.scenario.recreate()
            attach(true)
            waitFor("Загружаем фото…")
            assertEquals(0, deliveries.get())
            resume.countDown()
            compose.waitUntil(10_000) { deliveries.get() == 1 }
            compose.waitForIdle()
            assertEquals(1, opens.get())
            assertEquals(1, deliveries.get())
            assertArrayEquals(bytes, photo.readBytes())
            assertFalse(TemporaryFiles.acquire(photo))
        } finally {
            resume.countDown()
            if (deliveries.get() > 0) {
                photo.delete()
                TemporaryFiles.release(photo)
            }
        }
    }

    @Test fun cancelStopsDeliveryAndReleasesFileForAnotherImport() {
        attach(false)
        try {
            begin()
            waitFor("Importing photo…")
            compose.onNodeWithText("Cancel").performClick()
            waitFor("Choose photo")
            assertTrue("Import kept reading after cancellation", closed.await(5, TimeUnit.SECONDS))
        } finally { resume.countDown() }
        compose.waitUntil(10_000) { !photo.exists() }
        assertEquals(0, deliveries.get())
        compose.activityRule.scenario.onActivity {
            assertTrue(ViewModelProvider(it)[GalleryImport::class.java].start(photo) { bytes.inputStream() })
        }
        compose.waitUntil(10_000) { deliveries.get() == 1 }
        assertFalse(photo.exists())
    }

    @Test fun inaccessibleStreamShowsErrorAndAllowsRetry() {
        attach(false)
        compose.activityRule.scenario.onActivity {
            assertTrue(ViewModelProvider(it)[GalleryImport::class.java].start(photo) { throw SecurityException() })
        }
        waitFor("No photo was captured. Try again or enter the details manually.")
        assertFalse(photo.exists())
        assertEquals(0, deliveries.get())
        compose.activityRule.scenario.onActivity {
            assertTrue(ViewModelProvider(it)[GalleryImport::class.java].start(photo) { bytes.inputStream() })
        }
        compose.waitUntil(10_000) { deliveries.get() == 1 }
        assertFalse(photo.exists())
    }

    @Test fun oversizedLabelExplainsLimitAndReleasesCopyForRetry() {
        attach(true)
        val source = File.createTempFile("large", ".jpg", instrumentation.targetContext.cacheDir)
        val size = 64L * 1024 * 1024 + 1
        try {
            java.io.RandomAccessFile(source, "rw").use { it.setLength(size) }
            compose.activityRule.scenario.onActivity {
                assertTrue(ViewModelProvider(it)[GalleryImport::class.java].start(photo) { source.inputStream() })
            }
            waitFor("Фото слишком большое. Выберите файл до 64 МиБ.")
            assertEquals(size, source.length())
            assertFalse(photo.exists())
            assertEquals(0, deliveries.get())
            compose.activityRule.scenario.onActivity {
                assertTrue(ViewModelProvider(it)[GalleryImport::class.java].start(photo) { bytes.inputStream() })
            }
            compose.waitUntil(10_000) { deliveries.get() == 1 }
            assertArrayEquals(bytes, photo.readBytes())
        } finally {
            source.delete()
            if (deliveries.get() > 0) {
                photo.delete()
                TemporaryFiles.release(photo)
            }
        }
    }
}
