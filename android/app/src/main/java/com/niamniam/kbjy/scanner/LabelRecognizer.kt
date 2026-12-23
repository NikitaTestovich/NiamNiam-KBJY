package com.niamniam.kbjy.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import androidx.core.graphics.scale
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import kotlin.math.roundToInt

object LabelRecognizer {
    private const val HEADER_RETRY_EDGE = 1400
    private const val RUSSIAN_RETRY_SCALE = 0.45

    fun recognize(context: Context, bitmap: Bitmap): ParsedLabel {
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
        var lines = emptyList<Rect>()
        val primary = checkNotNull(readText(root, bitmap, "eng+rus") { api, text ->
            if (!LabelParser.hasBasisHeader(text) && lineCandidate(text) != null) lines = nutritionLines(api)
        }) { "Could not initialize label OCR" }
        val (standard, sourceText) = recognizeStandard(root, bitmap, primary)
        val safe = standard.safeForAutofill()
        if (standard.conflicts.isNotEmpty()) return safe
        if (safe.basis == null && !LabelParser.hasBasisHeader(primary)) {
            if (lines.isNotEmpty()) {
                recoverPrintedLines(primary, readNutritionLines(root, bitmap, lines))?.let { return it }
            }
            LabelGridImage.detect(bitmap)?.let { grid ->
                readGrid(root, grid, bitmap, primary)?.let { return it }
            }
            var tableText = primary
            var previousPass: HeaderPass? = null
            val recovered = recoverLabelHeader(primary, sourceText) { pass ->
                previousPass = pass
                readHeader(root, bitmap, pass).also { tableText = it }
            } ?: safe
            return recovered.confirmTableRows(tableText) { next ->
                if (next == previousPass) "" else readHeader(root, bitmap, next)
            }
        }
        if (bitmap.width < bitmap.height) return safe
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
                is RuledLabel -> confirmedLabelCells(
                    grid.horizontal, grid.readCells(source, api, 84), grid.readCells(source, api, 112),
                )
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
