package com.niamniam.kbjy

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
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
    // Queue preview and tilt completions on the test scheduler instead of
    // resuming Compose frames inline on the image-processing worker.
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

    // Install the same initial UI on a fresh Activity. Only Android's saved state
    // can carry edits across recreation, and the old preview is disposed first.
    private fun launchRestorableCrop(content: @Composable () -> Unit): () -> Unit {
        val scenario = compose.activityRule.scenario
        fun attach() {
            scenario.onActivity { it.setContent(content = content) }
            compose.waitForIdle()
        }
        attach()
        return {
            compose.waitForIdle()
            scenario.recreate()
            attach()
        }
    }

    @Test fun dragRotateRestoreAndResetOnCompactScreen() {
        val file = File.createTempFile("crop-preview", ".png", context.cacheDir)
        val theme = mutableStateOf(AppTheme.LIGHT)
        val en = mutableStateOf(false)
        try {
            fixture(file)
            val recreate = launchRestorableCrop {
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
            recreate()
            waitFor("Распознать")
            assertEquals(rotated, position(1))
            click("Весь снимок")
            assertEquals("100%, 0%", position(1))
            compose.onNodeWithText("Ввести вручную").performScrollTo().assertIsDisplayed()
        } finally { file.delete() }
    }

    private fun searchFixture(blank: Boolean) {
        val file = File.createTempFile("table-search", ".png", context.cacheDir)
        try {
            val bitmap = Bitmap.createBitmap(900, 1100, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.WHITE)
            if (!blank) {
                val canvas = android.graphics.Canvas(bitmap)
                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 42f }
                listOf("Nutrition Facts", "Per 100 g", "Protein 5 g", "Fat 3 g", "Carbohydrates 10 g", "Energy 87 kcal")
                    .forEachIndexed { index, text -> canvas.drawText(text, 200f, 340f + 62 * index, paint) }
            }
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            compose.setContent {
                LabelCropScreen(file, LabelFrame(CropBox(0.05, 0.05, 0.95, 0.95)), true,
                    { _, _ -> error("Search must not submit values") }, {}, {}, { error("Preview failed") })
            }
            waitFor("Find table")
            click("Find table")
            val handle = compose.onNodeWithTag("crop-handle-0")
            if (blank) {
                waitFor("Could not isolate the table. Adjust the corners manually.")
            } else {
                waitFor("Restore previous crop")
                handle.assert(!hasStateDescription("5%, 5%"))
                click("Restore previous crop")
            }
            handle.assert(hasStateDescription("5%, 5%"))
        } finally { file.delete() }
    }

    @Test fun codeInsteadOfNutritionOffersRecropWithoutSubmittingOrOpeningLink() {
        val file = File.createTempFile("code-only", ".png", context.cacheDir)
        val link = "https://example.org/promo"
        val bits = com.google.zxing.MultiFormatWriter().encode(link, com.google.zxing.BarcodeFormat.QR_CODE, 600, 600)
        val image = Bitmap.createBitmap(IntArray(600 * 600) { i ->
            if (bits[i % 600, i / 600]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
        }, 600, 600, Bitmap.Config.ARGB_8888)
        val monitor = instrumentation.addMonitor(android.content.IntentFilter(Intent.ACTION_VIEW), null, true)
        try {
            file.outputStream().use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            val english = mutableStateOf(true)
            compose.setContent {
                LabelCropScreen(file, LabelFrame(), english.value, { _, _ -> error("No nutrition to submit") },
                    {}, {}, { error("Preview failed") })
            }
            waitFor("Find table")
            click("Find table")
            fun hint(text: String) = compose.waitUntil(30_000) {
                compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
            }
            hint("Use Scan")
            compose.runOnIdle { english.value = false }
            hint("выберите «Сканировать»")
            compose.onNodeWithText("Распознать").performClick()
            hint("Проверьте область снимка")
            compose.onNodeWithText(link, substring = true).assertDoesNotExist()
            compose.onNodeWithText("Изменить область").performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText("Проверьте область снимка").fetchSemanticsNodes().isEmpty()
            }
            waitFor("Выделите таблицу")
            assertTrue(file.exists())
            assertEquals(0, monitor.hits)
        } finally {
            instrumentation.removeMonitor(monitor)
            image.recycle()
            file.delete()
        }
    }

    @Test fun tableSearchIsReversible() = searchFixture(false)
    @Test fun blankImageKeepsManualCrop() = searchFixture(true)

    @Test fun perspectivePreviewRestoresCornersAndCanReturnToOriginalCrop() {
        val file = File.createTempFile("perspective", ".png", context.cacheDir)
        try {
            fixture(file)
            val bytes = file.readBytes()
            val recreate = launchRestorableCrop {
                LabelCropScreen(file, LabelFrame(CropBox(.1, .1, .9, .9)), false,
                    { _, _ -> error("Preview should not submit") }, {}, {}, { error("Preview failed") })
            }
            waitFor("Исправить перспективу")
            click("Исправить перспективу")
            waitFor("Проверить выравнивание")
            fun corner(i: Int) = compose.onNodeWithTag("crop-handle-$i")
            val right = corner(0).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.CustomActions]
                .single { it.label == "Вправо" }
            compose.runOnIdle { assertTrue(right.action()) }
            val moved = "5%, 0%"
            corner(0).assert(hasStateDescription(moved))
            corner(1).assert(hasStateDescription("100%, 0%"))
            corner(2).assert(hasStateDescription("0%, 100%"))
            compose.onNodeWithText("Проверить выравнивание").performClick()
            waitFor("Изменить углы")
            recreate()
            waitFor("Изменить углы")
            compose.onNodeWithContentDescription("Исправленная таблица").assertIsDisplayed()
            click("Изменить углы")
            waitFor("Вернуться к прямоугольной рамке")
            corner(0).assert(hasStateDescription(moved))
            click("Вернуться к прямоугольной рамке")
            waitFor("Найти таблицу")
            corner(0).assert(hasStateDescription("10%, 10%"))
            assertArrayEquals(bytes, file.readBytes())
        } finally { file.delete() }
    }

    @Test fun readsTrapezoidThroughCorrectedPreview() {
        val file = File.createTempFile("angled", ".png", context.cacheDir)
        val result = mutableStateOf<ParsedLabel?>(null)
        val quad = TableQuad.Full.move(0, .1, 0.0).move(1, -.1, 0.0)
        try {
            fixture(file, "nutrition-drink-ru.png")
            val source = checkNotNull(decodePhoto(file))
            val angled = simulatePerspective(source)
            file.outputStream().use { angled.compress(Bitmap.CompressFormat.PNG, 100, it) }
            angled.recycle()
            source.recycle()
            compose.setContent {
                LabelCropScreen(file, LabelFrame(quad = quad), true,
                    { frame, value -> assertEquals(quad, frame.quad); result.value = value },
                    {}, {}, { error("Correction failed") })
            }
            waitFor("Preview correction")
            compose.onNodeWithText("Preview correction").performClick()
            waitFor("Recognize")
            compose.onNodeWithText("Recognize").performClick()
            compose.waitUntil(45_000) { result.value != null }
            assertEquals(ParsedLabel(LabelBasis.PER_100_MILLILITERS, 45.0, 0.5, 0.1, 10.2), result.value)
        } finally { file.delete() }
    }

    @Test fun fineRotationPreservesCropAndSurvivesRecreation() {
        val file = File.createTempFile("fine-rotation", ".png", context.cacheDir)
        try {
            fixture(file)
            val original = file.readBytes()
            val recreate = launchRestorableCrop {
                LabelCropScreen(file, LabelFrame(CropBox(0.1, 0.1, 0.9, 0.9)), true,
                    { _, _ -> error("Unexpected OCR") }, {}, {}, { error("Preview failed") })
            }
            waitFor("Straighten rows")
            click("Straighten rows")
            waitFor("Rotation 0.00°")
            compose.onNodeWithContentDescription("Rotation").performSemanticsAction(
                androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(3.5f) }
            waitFor("Rotation 3.50°")
            recreate()
            waitFor("Rotation 3.50°")
            click("Reset angle and edit crop")
            waitFor("Full photo")
            compose.onNodeWithTag("crop-handle-0").assert(hasStateDescription("10%, 10%"))
            assertArrayEquals(original, file.readBytes())
        } finally { file.delete() }
    }

    @Test fun straighteningAlignsSlopedRowsAndPreservesTheSource() {
        val input = Bitmap.createBitmap(500, 300, Bitmap.Config.ARGB_8888)
        input.eraseColor(android.graphics.Color.WHITE)
        val canvas = android.graphics.Canvas(input)
        canvas.rotate(5f, 250f, 150f)
        val paint = android.graphics.Paint()
        for (y in 50..250 step 30) canvas.drawRect(40f, y.toFloat(), 460f, y + 6f, paint)
        val tilt = input.detectLabelTilt()
        assertEquals(5.0, tilt, 0.4)
        val aligned = input.straightenLabel(tilt)
        try {
            assertEquals(0.0, aligned.detectLabelTilt(), 0.0)
            assertTrue(aligned.width > input.width && aligned.height > input.height)
            assertEquals(android.graphics.Color.WHITE, aligned.getPixel(0, 0))
            assertFalse(input.isRecycled)
            assertSame(input, input.straightenLabel(0.0))
        } finally { input.recycle(); aligned.recycle() }
    }

    @Test fun galleryAndDirectOcrAgreeAndNextProductStartsEmpty() {
        val dir = checkNotNull(photo.parentFile).apply { mkdirs() }
        val original = File.createTempFile("label", ".png", dir)
        val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", original)
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != MediaStore.ACTION_PICK_IMAGES && intent.action != Intent.ACTION_OPEN_DOCUMENT) return null
                return Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(uri))
            }
        }
        instrumentation.addMonitor(monitor)
        try {
            fixture(original, "nutrition-drink-ru.png")
            val bytes = original.readBytes()
            val bitmap = requireNotNull(decodePhoto(original))
            val direct = try { LabelRecognizer.recognize(context, bitmap) } finally { bitmap.recycle() }
            assertEquals(LabelBasis.PER_100_MILLILITERS, direct.basis)
            val result = mutableStateOf<ParsedLabel?>(null)
            val product = mutableIntStateOf(1)
            compose.setContent {
                key(product.intValue) {
                    val session = rememberLabelPhotoSession(compose.activity)
                    if (result.value == null) {
                        LabelCaptureScreen(session, false) { label, failed ->
                            assertFalse(failed)
                            result.value = requireNotNull(label)
                        }
                    } else {
                        ManualFoodScreen(onSave = {}, recognized = result.value, labelPreview = {
                            LabelReviewPhoto(session, false) {}
                        })
                    }
                }
            }
            click("Выбрать фото")
            waitFor("Распознать")
            assertArrayEquals(bytes, photo.readBytes())
            compose.onNodeWithText("Распознать").performClick()
            compose.waitUntil(45_000) { result.value != null }
            compose.runOnIdle { assertEquals(direct, result.value) }
            waitFor("Изменить область")
            compose.runOnIdle { product.intValue++; result.value = null }
            waitFor("Выбрать фото")
            compose.runOnIdle { assertFalse(photo.exists()) }
            assertArrayEquals(bytes, original.readBytes())
        } finally {
            instrumentation.removeMonitor(monitor)
            original.delete()
        }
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
        val damaged = "interrupted image".toByteArray()
        val finished = mutableStateOf(false)
        compose.setContent {
            val session = rememberLabelPhotoSession(compose.activity)
            if (!finished.value) LabelCaptureScreen(session, true) { label, failed ->
                assertTrue(failed)
                assertNull(label?.calories)
                finished.value = true
            }
        }
        compose.activityRule.scenario.onActivity {
            val gallery = androidx.lifecycle.ViewModelProvider(it)[GalleryImport::class.java]
            assertTrue(gallery.start(photo) { damaged.inputStream() })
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
