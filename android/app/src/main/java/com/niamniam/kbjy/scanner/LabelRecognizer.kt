package com.niamniam.kbjy.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import kotlin.math.roundToInt

object LabelRecognizer {
    private const val HEADER_RETRY_EDGE = 1400
    private const val RUSSIAN_RETRY_SCALE = 0.45

    @Synchronized
    private fun languageFiles(context: Context): File {
        val root = File(context.filesDir, "tesseract")
        val directory = File(root, "tessdata")
        check(directory.mkdirs() || directory.isDirectory)
        for (language in listOf("rus", "eng")) {
            val target = File(directory, "$language.traineddata")
            if (!target.exists()) {
                val temporary = File(directory, "$language.tmp")
                context.assets.open("tessdata/$language.traineddata").use { input ->
                    temporary.outputStream().use { output -> input.copyTo(output) }
                }
                check(temporary.renameTo(target))
            }
        }
        return root
    }

    internal fun findTable(context: Context, preview: Bitmap): CropBox? {
        val root = languageFiles(context)
        var box: CropBox? = null
        val original = readText(root, preview, "eng+rus", sparse = true) { api, text ->
            if (text.isNotBlank()) box = tableRegion(preview.width, preview.height, readTableLines(api))
        }
        if (box != null || original.isNullOrBlank()) return box
        val leveled = evenLabelLighting(preview)
        try {
            readText(root, leveled, "eng+rus", autoLayout = true) { api, text ->
                if (text.isNotBlank()) box = tableRegion(preview.width, preview.height, readTableLines(api))
            }
            return box?.let { keepStripHeading(preview.width, preview.height, it, original) }
        } finally {
            leveled.recycle()
        }
    }

    fun recognize(context: Context, bitmap: Bitmap): ParsedLabel =
        recognize(context, bitmap, onPrimaryRead = {})

    internal fun recognize(context: Context, bitmap: Bitmap, onPrimaryRead: () -> Unit): ParsedLabel =
        readLabel(languageFiles(context), bitmap, onPrimaryRead).safeForAutofill()

    private fun readLabel(root: File, bitmap: Bitmap, onPrimaryRead: () -> Unit): ParsedLabel {
        var lines = NutritionLines()
        var macroBand: TableLine? = null
        var pairBand: TableLine? = null
        var pairRows: MacroRows? = null
        var carbRegion: TableLine? = null
        var energyRegion: TableLine? = null
        var decimalRegion: TableLine? = null
        var paragraph: TableLine? = null
        val small = bitmap.width in 320..1000 && bitmap.height <= bitmap.width
        var fatDigit: android.graphics.Rect? = null
        var drink: Pair<Int, List<TableLine>>? = null
        val primary = checkNotNull(readText(root, bitmap, "eng+rus") { api, text ->
            if (text.contains("RWS", ignoreCase = true)) drinkServingVolume(text)?.let { volume ->
                drink = volume to readTableLines(api, TessBaseAPI.PageIteratorLevel.RIL_WORD)
            }
            if (text.contains("кдж", true) && splitEnergy.containsMatchIn(text.lowercase())) {
                decimalRegion = decimalEnergyRegion(readTableLines(api, TessBaseAPI.PageIteratorLevel.RIL_WORD),
                    bitmap.width, bitmap.height)
            }
            if (small && needsFatDigit(text)) fatDigit = fatDigitBounds(api)
            if (bitmap.width >= 2 * bitmap.height && printedEnergyPair.containsMatchIn(text.lowercase()) &&
                text.lineSequence().singleOrNull { it.contains("энергетическая ценность", true) }
                    ?.lowercase()?.substringBefore("энергетическая")?.none { it.isDigit() } == true &&
                !text.contains("углевод", true) && !text.contains("сахар", true)) {
                carbRegion = wrappedCarbRegion(readTableLines(api, TessBaseAPI.PageIteratorLevel.RIL_WORD), bitmap.height)
            }
            if (bitmap.width >= 2 * bitmap.height && hasParagraphLine(text)) {
                val words = readTableLines(api, TessBaseAPI.PageIteratorLevel.RIL_WORD)
                energyRegion = paragraphEnergyRegion(words, bitmap.width)
                paragraph = energyRegion?.let { paragraphBand(words, it, bitmap.height) }
            }
            if (hasMacroLine(text) && !LabelParser.hasBasisHeader(text)) {
                macroBand = readTableLines(api).singleOrNull { hasMacroLine(it.text) }
            } else if (hasDamagedPair(text)) {
                pairBand = readTableLines(api).singleOrNull { hasDamagedPair(it.text) }
                if (pairBand != null) {
                    pairRows = macroRows(readTableLines(api, TessBaseAPI.PageIteratorLevel.RIL_WORD), bitmap.width, bitmap.height)
                }
            }
            if (!LabelParser.hasBasisHeader(text) && lineCandidate(text) != null) lines = nutritionLines(api)
        }) { "Could not initialize label OCR" }
        onPrimaryRead()
        if (small) {
            recoverSmallPrint(primary) { language, enlarged ->
                val input = if (enlarged) bitmap.scale(1100,
                    (bitmap.height * 1100.0 / bitmap.width).roundToInt().coerceAtLeast(1)) else bitmap
                try {
                    readText(root, input, language).orEmpty()
                } finally {
                    if (input !== bitmap) input.recycle()
                }
            }?.let { return it }
        }
        val (standard, sourceText) = recognizeStandard(root, bitmap, primary)
        val safe = standard.safeForAutofill()
        if (standard.conflicts.isNotEmpty()) return safe
        val confirmedEnergy = safe.confirmCaloriesBesideSplitKj(sourceText) {
            readText(root, bitmap, "rus", sparse = true).orEmpty()
        }
        if (confirmedEnergy != safe) return confirmedEnergy
        if (LabelField.CALORIES in safe.conflicts && sourceText == primary) {
            decimalRegion?.let { region ->
                readMacroBand(root, bitmap, region = region, border = 20) { _, read ->
                    recoverDecimalEnergy(primary, standard, read)
                }?.let { return it }
            }
        }
        if (standard.hasNoNutrition() || standard == ParsedLabel(LabelBasis.PER_100_GRAMS, null, null, null, null)) {
            if (small && primary.contains("сахарозы", true)) {
                readSugarPanel(root, bitmap, primary)?.let { return it }
            }
            val adjacent = hasAminoTable(primary)
            if (adjacent || bitmap.width > bitmap.height && primary.contains('/')) {
                panelCalories(primary)?.let { kcal ->
                    readIsolatedPanel(root, bitmap, adjacent, kcal)?.let { return it }
                }
            }
        }
        fun retryParagraph(label: ParsedLabel): ParsedLabel? {
            if (label != ParsedLabel(LabelBasis.PER_100_GRAMS, null, null, null, null)) return null
            confirmWrappedNutrition(primary) {
                readText(root, bitmap, "rus", autoLayout = true).orEmpty()
            }?.let { return it }
            pairBand?.let { row ->
                pairRows?.let { rows ->
                    readMacroBand(root, bitmap, rows.first, region = rows.second, singleLine = true) { first, second ->
                        recoverMacroRows(primary, first, second)
                    }?.let { return it }
                }
                return readMacroBand(root, bitmap, row, padding = 2) { read, _ ->
                    recoverMacroPair(primary, read)
                }
            }
            if (bitmap.width < 2 * bitmap.height) return null
            if (!hasParagraphLine(primary)) {
                if (!printedEnergyPair.containsMatchIn(primary.lowercase())) return null
                return readMacroBand(root, bitmap, region = carbRegion) { read, line ->
                    recoverWrappedEnergy(primary, read)?.withWrappedCarbs(line)
                }
            }
            return readMacroBand(root, bitmap, row = paragraph, region = energyRegion) { read, line ->
                recoverParagraphGrams(primary, line, read)
            }
        }
        retryParagraph(standard)?.let { return it }
        if (safe.fat == null) fatDigit?.let { return safe.readFatDigit(root, bitmap, it) }
        if (safe.basis == null && !LabelParser.hasBasisHeader(primary)) {
            if (safe.hasNoNutrition() && bitmap.width in 1000..2000 && bitmap.width >= 4 * bitmap.height) {
                recoverCurvedLabel(primary) { width ->
                    val leveled = levelColumns(bitmap)
                    val wide = try { leveled.scale(width, bitmap.height) } finally { leveled.recycle() }
                    val adjusted = try { evenLabelLighting(wide) } finally { wide.recycle() }
                    try {
                        readText(root, adjusted, "rus").orEmpty()
                    } finally {
                        adjusted.recycle()
                    }
                }?.let { return it }
            }
            macroBand?.let { row ->
                readMacroBand(root, bitmap, row, padding = 3) { read, _ ->
                    recoverMacroLine(primary, read)
                }?.let { return it }
            }
            if (lines.anchors.isNotEmpty()) {
                val repeated = readNutritionLines(root, bitmap, lines.anchors)
                recoverPrintedLines(primary, repeated) {
                    lines.macros?.let { readDrinkRow(root, bitmap, it) }.orEmpty()
                }?.let { return it }
            }
            LabelGridImage.detect(bitmap)?.let { grid ->
                readGrid(root, grid, bitmap, primary)?.let { return it }
            }
            var tableText = primary
            var previousPass: HeaderPass? = null
            val recovered = recoverLabelHeader(primary, sourceText) { pass ->
                previousPass = pass
                readHeader(root, bitmap, pass).also { tableText = it }
            } ?: recoverProductPanel(primary, sourceText) { pass ->
                val ratio = pass.edge.toDouble() / maxOf(bitmap.width, bitmap.height)
                val input = bitmap.scale(maxOf(1, (bitmap.width * ratio).toInt()), maxOf(1, (bitmap.height * ratio).toInt()))
                try {
                    readText(root, input, "rus", sparse = pass.sparse).orEmpty()
                } finally {
                    if (input !== bitmap) input.recycle()
                }
            } ?: safe
            if (recovered.basis == LabelBasis.PER_100_MILLILITERS && recovered.calories != null &&
                previousPass == HeaderPass.ENGLISH_BLOCK) {
                drink?.let { (volume, words) ->
                    return recovered.readDrinkDecimals(root, bitmap, volume, words, tableText)
                }
            }
            var repeated = ""
            val confirmed = recovered.confirmTableRows(tableText) { next ->
                if (next == previousPass) "" else readHeader(root, bitmap, next).also { repeated = it }
            }
            retryParagraph(confirmed)?.let { return it }
            if (bitmap.width !in 1000..1999 || bitmap.height > bitmap.width) return confirmed
            return confirmed.retryMissingUnits(tableText, repeated) { width ->
                val enlarged = bitmap.scale(width, (width.toDouble() * bitmap.height / bitmap.width).toInt().coerceAtLeast(1))
                try {
                    readText(root, enlarged, "eng").orEmpty()
                } finally {
                    enlarged.recycle()
                }
            }
        }
        if (bitmap.width < bitmap.height) return safe
        if (small && safe == standard && safe.basis == LabelBasis.PER_100_GRAMS) {
            if (safe == ParsedLabel(LabelBasis.PER_100_GRAMS, null, null, null, null) && hasPalePanelHeading(primary)) {
                readPalePanel(root, bitmap)?.let { return it }
            }
            return safe.recoverProductRows(primary) { enlarge ->
                val input = if (enlarge) bitmap.scale(bitmap.width * 18 / 10, bitmap.height * 18 / 10) else bitmap
                try {
                    val adjusted = evenLabelLighting(input)
                    try {
                        readText(root, adjusted, "rus").orEmpty()
                    } finally {
                        adjusted.recycle()
                    }
                } finally {
                    if (input !== bitmap) input.recycle()
                }
            }
        }
        if (safe != standard && LabelParser.singleBasis(sourceText) == LabelBasis.PER_100_GRAMS &&
            photoSampleSize(bitmap.width * 3 / 2, bitmap.height) == 1) {
            fun wider(percent: Int): String {
                val wide = bitmap.scale(bitmap.width * percent / 100, bitmap.height)
                return try {
                    readText(root, wide, "rus").orEmpty()
                } finally {
                    if (wide !== bitmap) wide.recycle()
                }
            }
            return safe.fillConfirmed(wider(150), wider(140))
        }
        if (safe.basis == LabelBasis.PER_100_MILLILITERS && safe.calories != null &&
            safe.carbs == null && safe.protein == null && safe.fat == null &&
            LabelParser.singleBasis(sourceText) == safe.basis) {
            return readDrink(root, bitmap, safe)
        }
        return safe
    }

    // Invert the red channel once to separate white type from a patterned blue background.
    private fun readSugarPanel(root: File, source: Bitmap, primary: String): ParsedLabel? {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        for (i in pixels.indices) {
            val tone = 255 - Color.red(pixels[i])
            pixels[i] = Color.rgb(tone, tone, tone)
        }
        val dark = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        val api = TessBaseAPI()
        try {
            if (!api.init(root.absolutePath, "rus")) return null
            api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK)
            return recoverSugarRows(primary) { width ->
                val input = dark.scale(width, maxOf(1, h * width / w))
                try {
                    api.setImage(input)
                    api.getUTF8Text().orEmpty()
                } finally {
                    api.clear()
                    if (input !== dark) input.recycle()
                }
            }
        } finally {
            api.recycle()
            dark.recycle()
        }
    }

    private fun readIsolatedPanel(root: File, source: Bitmap, adjacent: Boolean, kcal: Int): ParsedLabel? {
        val panel = if (adjacent) {
            var area: PixelCrop? = null
            readText(root, source, "eng+rus", sparse = true) { api, _ ->
                area = nutritionBesideAmino(source.width, source.height, readTableLines(api))
            }
            val box = area ?: return null
            Bitmap.createBitmap(source, box.left, box.top, box.right - box.left, box.bottom - box.top)
        } else source
        val api = TessBaseAPI()
        try {
            if (photoSampleSize(panel.width * 180 / 100, panel.height) != 1 ||
                !api.init(root.absolutePath, "rus")) return null
            return confirmNutritionPanel(kcal) { percent ->
                val input = panel.scale(panel.width * percent / 100, panel.height)
                try {
                    api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT)
                    api.setImage(input)
                    api.getUTF8Text()
                    val lines = readTableLines(api)
                    api.clear()
                    readNutritionPanel(lines) { cell ->
                        if (cell.right > input.width || cell.top < 0) return@readNutritionPanel ""
                        val digit = Bitmap.createBitmap(input, cell.left, cell.top,
                            cell.right - cell.left, cell.bottom - cell.top)
                        try {
                            api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_LINE)
                            api.setImage(digit)
                            api.getUTF8Text().orEmpty()
                        } finally {
                            api.clear()
                            digit.recycle()
                        }
                    }
                } finally {
                    if (input !== panel) input.recycle()
                }
            }
        } finally {
            api.recycle()
            if (panel !== source) panel.recycle()
        }
    }

    private fun readMacroBand(
        root: File, source: Bitmap, row: TableLine? = null, padding: Int = 0,
        region: TableLine? = null, singleLine: Boolean = false, border: Int = 0,
        recover: (read: (Int) -> String, readLine: (Int) -> String) -> ParsedLabel?,
    ): ParsedLabel? {
        val band = if (row == null) source else {
            val pad = padding * (row.bottom - row.top)
            val top = maxOf(0, row.top - pad)
            val bottom = minOf(source.height, row.bottom + pad)
            Bitmap.createBitmap(source, 0, top, source.width, bottom - top)
        }
        val api = TessBaseAPI()
        try {
            if (!api.init(root.absolutePath, "rus")) return null
            if (singleLine) api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_LINE)
            fun read(image: Bitmap, percent: Int): String {
                val width = image.width * percent / 100
                if (photoSampleSize(width, image.height) != 1) return ""
                val scaled = image.scale(width, image.height)
                val input = if (border == 0) scaled else createBitmap(width + 2 * border, image.height + 2 * border).also {
                    it.eraseColor(Color.WHITE)
                    Canvas(it).drawBitmap(scaled, border.toFloat(), border.toFloat(), null)
                    if (scaled !== image) scaled.recycle()
                }
                return try {
                    api.setImage(input)
                    api.getUTF8Text().orEmpty()
                } finally {
                    api.clear()
                    if (input !== image) input.recycle()
                }
            }
            var strip: Bitmap? = null
            fun readLine(percent: Int): String {
                if (region == null) return ""
                val image = strip ?: Bitmap.createBitmap(source, region.left, region.top,
                    region.right - region.left, region.bottom - region.top).also {
                    strip = it
                    api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_LINE)
                }
                return read(image, percent)
            }
            return try {
                recover({ read(band, it) }, ::readLine)
            } finally {
                if (strip !== source) strip?.recycle()
            }
        } finally {
            api.recycle()
            if (band !== source) band.recycle()
        }
    }

    private fun readHeader(root: File, bitmap: Bitmap, pass: HeaderPass): String {
        val ratio = minOf(1.0, 1600.0 / maxOf(bitmap.width, bitmap.height))
        val input = bitmap.scale(maxOf(1, (bitmap.width * ratio).roundToInt()), maxOf(1, (bitmap.height * ratio).roundToInt()))
        return try {
            when (pass) {
                HeaderPass.RUSSIAN_SPARSE -> readText(root, input, "rus", sparse = true)
                HeaderPass.ENGLISH_BLOCK -> readText(root, input, "eng")
                HeaderPass.ENGLISH_AUTO -> readText(root, input, "eng", autoLayout = true)
                HeaderPass.ENGLISH_SPARSE -> readText(root, input, "eng", sparse = true)
            }.orEmpty()
        } finally {
            if (input !== bitmap) input.recycle()
        }
    }

    private fun readGrid(root: File, grid: DetectedLabelGrid, source: Bitmap, original: String): ParsedLabel? {
        val api = TessBaseAPI()
        try {
            if (!api.init(root.absolutePath, "rus")) return null
            val table = when (grid) {
                is RuledLabel -> grid.confirmWithProteinRetry(
                    grid.readCells(source, api, 84), grid.readCells(source, api, 112),
                ) { box, height -> grid.copy(cells = listOf(box)).readCells(source, api, height).single() }
                is LabelGridImage -> {
                    fun scan(scale: Int) = grid.read(scale) { cell, block ->
                        api.setPageSegMode(if (block) TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK else TessBaseAPI.PageSegMode.PSM_SINGLE_LINE)
                        api.setImage(cell)
                        try { api.getUTF8Text().orEmpty() } finally { api.clear() }
                    }
                    confirmedGrid(scan(100), scan(75))
                }
            } ?: return null
            return table.takeIf {
                printedEnergy.findAll(original).all { match ->
                    match.groupValues[1].replace(',', '.').toDoubleOrNull() == table.calories
                }
            }
        } finally {
            api.recycle()
        }
    }

    private fun readDrink(root: File, bitmap: Bitmap, label: ParsedLabel): ParsedLabel {
        val ratio = minOf(1.0, 1200.0 / bitmap.width)
        val input = bitmap.scale((bitmap.width * ratio).roundToInt(), maxOf(1, (bitmap.height * ratio).roundToInt()))
        try {
            val sparse = readText(root, input, "rus", sparse = true) ?: return label
            val contrast = evenLabelLighting(input)
            return try {
                label.confirmDrink(sparse, readText(root, contrast, "rus").orEmpty())
            } finally { contrast.recycle() }
        } finally {
            if (input !== bitmap) input.recycle()
        }
    }

    private fun recognizeStandard(root: File, bitmap: Bitmap, primary: String): Pair<ParsedLabel, String> {
        // Preserve ambiguous or conflicting headers for manual review.
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest > HEADER_RETRY_EDGE && !LabelParser.hasBasisHeader(primary)) {
            val ratio = HEADER_RETRY_EDGE.toDouble() / longest
            val reduced = bitmap.scale(
                (bitmap.width * ratio).roundToInt().coerceAtLeast(1),
                (bitmap.height * ratio).roundToInt().coerceAtLeast(1),
                filter = true,
            )
            try {
                val retry = readText(root, reduced, "eng+rus").orEmpty()
                if (bitmap.width >= bitmap.height && !LabelParser.hasBasisHeader(retry)) {
                    recoverMissingHeader(primary) { width -> readColourLabel(root, bitmap, width) }?.let { return it to primary }
                }
                return parseImage(root, reduced, retry) to retry
            } finally {
                if (reduced !== bitmap) reduced.recycle()
            }
        }
        return parseImage(root, bitmap, primary) to primary
    }

    private fun parseImage(root: File, bitmap: Bitmap, text: String): ParsedLabel =
        parseLabelWithRetry(
            text,
            readEnglish = {
                readText(root, bitmap, "eng", autoLayout = text.contains("Nutrition Facts", ignoreCase = true)).orEmpty()
            },
            readRussian = { mode ->
                when (mode) {
                    RussianPass.ORIGINAL -> readText(root, bitmap, "rus").orEmpty()
                    RussianPass.SMALLER -> readSmallerImage(root, bitmap)
                    RussianPass.EVEN_LIGHTING -> {
                        val adjusted = evenLabelLighting(bitmap)
                        try {
                            readText(root, adjusted, "rus", autoLayout = true).orEmpty()
                        } finally {
                            adjusted.recycle()
                        }
                    }
                }
            },
        )

    // On coloured packaging the red channel can preserve letters lost in the mixed greyscale image.
    private fun readColourLabel(root: File, source: Bitmap, width: Int): String {
        val height = (source.height.toDouble() * width / source.width).roundToInt().coerceAtLeast(1)
        val scaled = source.scale(width, height, filter = true)
        try {
            val adjusted = evenLabelLighting(scaled, redChannelOnly = true)
            return try {
                readText(root, adjusted, "rus").orEmpty()
            } finally { adjusted.recycle() }
        } finally {
            if (scaled !== source) scaled.recycle()
        }
    }

    private fun readSmallerImage(root: File, bitmap: Bitmap): String {
        val width = (bitmap.width * RUSSIAN_RETRY_SCALE).roundToInt()
        val height = (bitmap.height * RUSSIAN_RETRY_SCALE).roundToInt()
        if (width < 1 || height < 1) return ""
        val smaller = bitmap.scale(width, height, filter = true)
        return try {
            readText(root, smaller, "eng+rus").orEmpty()
        } finally {
            if (smaller !== bitmap) smaller.recycle()
        }
    }

    private fun readText(
        root: File, bitmap: Bitmap, language: String, autoLayout: Boolean = false, sparse: Boolean = false,
        inspect: ((TessBaseAPI, String) -> Unit)? = null,
    ): String? {
        val api = TessBaseAPI()
        try {
            if (!api.init(root.absolutePath, language)) return null
            if (autoLayout) api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
            if (sparse) api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT)
            api.setImage(bitmap)
            return api.getUTF8Text().orEmpty().also { inspect?.invoke(api, it) }
        } finally {
            api.recycle()
        }
    }
}
