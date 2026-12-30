package com.niamniam.kbjy

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.googlecode.tesseract.android.TessBaseAPI
import com.niamniam.kbjy.scanner.decodePhoto
import com.niamniam.kbjy.scanner.evenLabelLighting
import com.niamniam.kbjy.scanner.levelColumns
import com.niamniam.kbjy.scanner.LabelBasis
import com.niamniam.kbjy.scanner.LabelRecognizer
import com.niamniam.kbjy.scanner.ParsedLabel
import com.niamniam.kbjy.scanner.LabelGridImage
import com.niamniam.kbjy.scanner.RuledLabel
import com.niamniam.kbjy.scanner.readCells
import com.niamniam.kbjy.scanner.nutritionLines
import com.niamniam.kbjy.scanner.readNutritionLines
import com.niamniam.kbjy.scanner.readDrinkRow
import com.niamniam.kbjy.scanner.readTableLines
import com.niamniam.kbjy.scanner.readNutritionPanel
import com.niamniam.kbjy.scanner.readPalePanel
import com.niamniam.kbjy.scanner.confirmNutritionPanel
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LabelRecognizerTest {
    @Test fun lightPrintNeedsClearSpaceBeforeTheAmountColumn() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val image = Bitmap.createBitmap(640, 320, Bitmap.Config.ARGB_8888)
        try {
            image.eraseColor(android.graphics.Color.WHITE)
            val canvas = android.graphics.Canvas(image)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 24f
                color = android.graphics.Color.rgb(145, 174, 192)
            }
            canvas.drawRect(20f, 90f, 620f, 240f, paint)
            paint.color = android.graphics.Color.WHITE
            canvas.drawText("Жиры", 42f, 173f, paint)
            canvas.drawText("1,5 г", 545f, 173f, paint)
            canvas.drawText("Углеводы", 42f, 223f, paint)
            canvas.drawText("4,7 г", 545f, 223f, paint)
            paint.color = android.graphics.Color.BLACK
            canvas.drawText("Пищевая ценность 100 г продукта", 40f, 65f, paint)
            canvas.drawText("186,4 кДж (44,3 ккал)", 384f, 286f, paint)
            LabelRecognizer.recognize(context, image)
            val root = File(context.filesDir, "tesseract")
            assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, 44.3, null, 1.5, 4.7), readPalePanel(root, image))
            paint.color = android.graphics.Color.WHITE
            canvas.drawText("2,5 г", 350f, 173f, paint)
            assertEquals(null, readPalePanel(root, image))
        } finally {
            image.recycle()
        }
    }

    @Test fun horizontalPanelKeepsProteinFromItsOwnColumn() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val source = Bitmap.createBitmap(1200, 620, Bitmap.Config.ARGB_8888)
        val api = TessBaseAPI()
        try {
            source.eraseColor(android.graphics.Color.WHITE)
            val canvas = android.graphics.Canvas(source)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 48f }
            canvas.drawText("Пищевая ценность 100 г продукта", 80f, 85f, paint)
            listOf("Белки", "Жиры", "Углеводы").forEachIndexed { index, name ->
                val x = 70f + 375 * index
                canvas.drawText(name, x, 200f, paint)
                canvas.drawText(listOf("12,5 г", "5,5 г", "2,0 г")[index], x, 290f, paint)
            }
            canvas.drawText("Энергетическая ценность (калорийность)", 70f, 405f, paint)
            canvas.drawText("452 кДж/108 ккал", 260f, 505f, paint)
            LabelRecognizer.recognize(context, source)
            check(api.init(File(context.filesDir, "tesseract").absolutePath, "rus"))
            api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT)
            val diagnostic = mutableListOf<String>()
            val result = confirmNutritionPanel(108) { scale ->
                val image = Bitmap.createScaledBitmap(source, source.width * scale / 165, source.height, true)
                try {
                    api.setImage(image)
                    diagnostic += api.getUTF8Text().orEmpty()
                    readNutritionPanel(readTableLines(api)) { "" }
                } finally {
                    api.clear()
                    if (image !== source) image.recycle()
                }
            }
            assertEquals(diagnostic.toString(), ParsedLabel(LabelBasis.PER_100_GRAMS, 108.0, 12.5, 5.5, 2.0), result)
        } finally {
            api.recycle()
            source.recycle()
        }
    }

    @Test fun smallRussianFatDigitIsReadFromTheImage() {
        val expected = ParsedLabel(LabelBasis.PER_100_GRAMS, 120.0, 5.0, 3.0, 20.0)
        for (width in listOf(480, 720, 960)) verifyLabel("nutrition-ru.png", expected, width)
    }

    @Test fun smallPrintNeedsTheRightBasisAndBothColumnsInTheRightOrder() {
        verifyLabel("nutrition-en.png", ParsedLabel(LabelBasis.PER_100_GRAMS, 120.0, 5.0, 3.0, 20.0), 480)
        verifyLabel("nutrition-drink-ru.png", ParsedLabel(LabelBasis.PER_100_MILLILITERS, 45.0, 0.5, 0.1, 10.2), 480)
        val table = ParsedLabel(LabelBasis.PER_100_GRAMS, 200.0, 10.0, 8.0, 22.0)
        for (width in listOf(480, 960)) verifyLabel("nutrition-two-columns.png", table, width)
    }

    @Test fun readsSharedUnitsFromAPrintedTwoColumnLabel() {
        checkServingLabel("Energy (kcal)    200    100")
    }

    @Test fun readsTwoPrintedEnergyPairs() {
        checkServingLabel("Energy (kJ/kcal) 840/200 420/100")
    }

    private fun checkServingLabel(energy: String) {
        val source = Bitmap.createBitmap(1320, 620, Bitmap.Config.ARGB_8888)
        try {
            source.eraseColor(android.graphics.Color.WHITE)
            val canvas = android.graphics.Canvas(source)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 64f }
            listOf("Per 100 g    Per serving (50 g)", energy,
                "Protein (g)    10    5", "Fat (g)    8    4", "Carbohydrates (g)    22    11")
                .forEachIndexed { index, text -> canvas.drawText(text, 60f, 100f + index * 110f, paint) }
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val result = LabelRecognizer.recognize(context, source)
            val expected = ParsedLabel(LabelBasis.PER_100_GRAMS, 200.0, 10.0, 8.0, 22.0)
            val diagnostic = if (result == expected) "" else listOf("eng+rus", "eng").joinToString("\n") {
                readDiagnosticText(context, source, it).orEmpty()
            }
            assertEquals(diagnostic, expected, result)
        } finally {
            source.recycle()
        }
    }

    @Test fun repeatReadsOnlyTheCombinedRowInsideTheNutritionPanel() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val source = Bitmap.createBitmap(1500, 360, Bitmap.Config.ARGB_8888)
        val api = TessBaseAPI()
        try {
            source.eraseColor(android.graphics.Color.WHITE)
            val canvas = android.graphics.Canvas(source)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 52f }
            listOf("Пищевая ценность 100 мл молока", "Белки - 3,1 г Жиры - 3,2 г Углеводы - 4,7 г",
                "Энергетическая ценность 250 кДж / 60 ккал").forEachIndexed { index, text ->
                canvas.drawText(text, 25f, 75f + index * 100f, paint)
            }
            LabelRecognizer.recognize(context, source)
            val root = File(context.filesDir, "tesseract")
            check(api.init(root.absolutePath, "eng+rus"))
            api.setImage(source)
            api.getUTF8Text()
            val row = checkNotNull(nutritionLines(api).macros)
            val read = readDrinkRow(root, source, row).replace(',', '.')
            org.junit.Assert.assertTrue(read, "3.1" in read && "3.2" in read && "100" !in read && "ккал" !in read)
        } finally {
            api.recycle()
            source.recycle()
        }
    }

    @Test fun readsThreeSeparateNamedCellsWithoutTheirNeighboursOnPalePaper() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bitmap = Bitmap.createBitmap(1200, 720, Bitmap.Config.ARGB_8888)
        val api = TessBaseAPI()
        try {
            bitmap.eraseColor(android.graphics.Color.rgb(215, 210, 192))
            val canvas = android.graphics.Canvas(bitmap)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                strokeWidth = 6f
                textSize = 55f
            }
            for (y in listOf(25f, 210f, 480f, 690f)) canvas.drawLine(18f, y, 1182f, y, paint)
            for (x in listOf(400f, 800f)) canvas.drawLine(x, 210f, x, 480f, paint)
            canvas.drawText("Пищевая ценность 100 г продукта", 90f, 130f, paint)
            val names = listOf("Белки", "Жиры", "Углеводы")
            for ((i, title) in names.withIndex()) {
                canvas.drawText(title, 80f + 400 * i, 320f, paint)
                canvas.drawText(listOf("7,0 г", "3,5 г", "13 г")[i], 80f + 400 * i, 410f, paint)
            }
            canvas.drawText("469,5 кДж / 111,5 ккал", 120f, 600f, paint)
            LabelRecognizer.recognize(context, bitmap)
            check(api.init(File(context.filesDir, "tesseract").absolutePath, "rus"))
            val layout = LabelGridImage.detect(bitmap) as RuledLabel
            val cells = layout.readCells(bitmap, api, 112)
            assertEquals(5, cells.size)
            for ((i, name) in names.withIndex()) {
                assertEquals(cells.toString(), listOf(name), names.filter { it in cells[i + 1] })
            }
        } finally {
            api.recycle()
            bitmap.recycle()
        }
    }

    @Test fun isolatedRowsReadTheHeadingAndEnergyWithoutTheSurroundingText() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.filesDir, "tesseract")
        val source = Bitmap.createBitmap(1500, 460, Bitmap.Config.ARGB_8888)
        val api = TessBaseAPI()
        try {
            source.eraseColor(android.graphics.Color.WHITE)
            val canvas = android.graphics.Canvas(source)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 52f }
            listOf("Пищевая ценность 100 г продукта", "Белки 5 г", "Жиры 3 г", "Углеводы 20 г",
                "Энергетическая ценность 500 кДж / 120 ккал").forEachIndexed { index, text ->
                canvas.drawText(text, 25f, 65f + index * 80f, paint)
            }
            LabelRecognizer.recognize(context, source)
            check(api.init(root.absolutePath, "rus"))
            api.setImage(source)
            api.getUTF8Text()
            val detected = nutritionLines(api)
            assertEquals(null, detected.macros)
            val lines = detected.anchors
            assertEquals(2, lines.size)
            val raw = readNutritionLines(root, source, lines)
            org.junit.Assert.assertTrue(raw, "100" in raw && "120" in raw && "Белки" !in raw)
            assertEquals("", readNutritionLines(root, source, lines.reversed()))
            assertEquals("", readNutritionLines(root, source, lines.take(1)))
        } finally {
            api.recycle()
            source.recycle()
        }
    }

    @Test fun redChannelSeparatesColoursWithEqualGreyscaleIntensity() {
        val source = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        source.eraseColor(android.graphics.Color.rgb(200, 0, 0))
        source.setPixel(8, 8, android.graphics.Color.rgb(0, 100, 0))
        val mixed = evenLabelLighting(source)
        val isolated = evenLabelLighting(source, redChannelOnly = true)
        try {
            assertEquals(mixed.getPixel(0, 0), mixed.getPixel(8, 8))
            assertEquals(android.graphics.Color.BLACK, isolated.getPixel(8, 8))
            assertEquals(android.graphics.Color.rgb(0, 100, 0), source.getPixel(8, 8))
        } finally {
            mixed.recycle()
            isolated.recycle()
            source.recycle()
        }
    }

    @Test fun shadedEdgeAndBrightCentreKeepTheirOwnContrast() {
        val source = Bitmap.createBitmap(19, 2, Bitmap.Config.ARGB_8888)
        fun grey(tone: Int) = android.graphics.Color.rgb(tone, tone, tone)
        for (x in 0 until source.width) {
            val background = if (x < 16) 240 else 60
            source.setPixel(x, 0, grey(background))
            source.setPixel(x, 1, grey(background - 30))
        }
        val result = levelColumns(source)
        try {
            for (x in listOf(0, 18)) {
                assertEquals(grey(255), result.getPixel(x, 0))
                assertEquals(grey(0), result.getPixel(x, 1))
            }
            assertEquals(grey(60), source.getPixel(18, 0))
        } finally {
            result.recycle()
            source.recycle()
        }
    }

    @Test fun localContrastPreservesDarkTextAndHandlesNarrowImagesWithoutChangingSource() {
        for ((width, height) in listOf(1 to 1, 2 to 25, 40 to 30)) {
            val source = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            source.eraseColor(android.graphics.Color.LTGRAY)
            source.setPixel(0, 0, android.graphics.Color.BLACK)
            val adjusted = evenLabelLighting(source)
            try {
                assertEquals(android.graphics.Color.BLACK, source.getPixel(0, 0))
                val background = adjusted.getPixel(width - 1, height - 1)
                assertEquals(android.graphics.Color.rgb(193, 193, 193), background)
                if (height > 1) assertEquals(android.graphics.Color.BLACK, adjusted.getPixel(0, 0))
            } finally {
                adjusted.recycle()
                source.recycle()
            }
        }
    }

    @Test
    fun bundledModelsReadClearRussianNutritionLabel() = verifyLabel(
        "nutrition-ru.png", ParsedLabel(LabelBasis.PER_100_GRAMS, 120.0, 5.0, 3.0, 20.0),
    )

    @Test
    fun bundledModelsReadClearEnglishNutritionLabel() = verifyLabel(
        "nutrition-en.png", ParsedLabel(LabelBasis.PER_100_GRAMS, 120.0, 5.0, 3.0, 20.0),
    )

    @Test
    fun bundledModelsReadRussianDrinkLabelWithDecimalCommas() = verifyLabel(
        "nutrition-drink-ru.png", ParsedLabel(LabelBasis.PER_100_MILLILITERS, 45.0, 0.5, 0.1, 10.2),
    )

    @Test
    fun bundledModelsReadThePer100GramsColumnOfANutritionTable() = verifyLabel(
        "nutrition-two-columns.png", ParsedLabel(LabelBasis.PER_100_GRAMS, 200.0, 10.0, 8.0, 22.0),
    )

    @Test fun largeCameraPhotoRecoversHeaderAndKeepsAmbiguousFatForReview() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val file = File.createTempFile("label", ".jpg", context.cacheDir)
        try {
            val source = instrumentation.context.assets.open("ocr/nutrition-ru.png").use {
                requireNotNull(BitmapFactory.decodeStream(it))
            }
            val large = Bitmap.createScaledBitmap(source, 4200, 4200 * source.height / source.width, true)
            if (source !== large) source.recycle()
            try {
                file.outputStream().use { check(large.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
            } finally {
                large.recycle()
            }
            val image = requireNotNull(decodePhoto(file))
            try {
                assertEquals(2100, image.width)
                val result = LabelRecognizer.recognize(context, image)
                // JPEG resampling can turn the digit 3 into Cyrillic З. Never guess a value.
                assertEquals(LabelBasis.PER_100_GRAMS, result.basis)
                assertEquals(120.0, result.calories)
                assertEquals(5.0, result.protein)
                assertEquals(20.0, result.carbs)
                org.junit.Assert.assertTrue("Unexpected fat: ${result.fat}", result.fat == null || result.fat == 3.0)
            } finally {
                image.recycle()
            }
        } finally {
            file.delete()
        }
    }

    private fun verifyLabel(filename: String, expected: ParsedLabel, width: Int? = null) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val source = instrumentation.context.assets.open("ocr/$filename").use { stream ->
            checkNotNull(BitmapFactory.decodeStream(stream)) { "Could not decode $filename" }
        }
        val image = if (width == null) source else {
            Bitmap.createScaledBitmap(source, width, Math.round(width.toFloat() * source.height / source.width), true)
                .also { if (it !== source) source.recycle() }
        }
        try {
            val result = LabelRecognizer.recognize(context, image)
            println("$filename: $result")
            val message = if (result == expected) filename else {
                val diagnostic = listOf("eng+rus", "eng").joinToString("\n") { language ->
                    "$language: ${readDiagnosticText(context, image, language)}"
                }
                "$filename OCR text:\n$diagnostic"
            }
            assertEquals(message, expected, result)
        } finally {
            image.recycle()
        }
    }

    private fun readDiagnosticText(context: Context, image: Bitmap, language: String): String? {
        val api = TessBaseAPI()
        try {
            val data = File(context.filesDir, "tesseract")
            if (!api.init(data.absolutePath, language)) return "Could not initialize diagnostic OCR"
            api.setImage(image)
            return api.getUTF8Text()
        } finally {
            api.recycle()
        }
    }
}
