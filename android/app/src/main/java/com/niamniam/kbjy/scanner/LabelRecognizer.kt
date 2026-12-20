package com.niamniam.kbjy.scanner

import android.content.Context
import android.graphics.Bitmap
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
        val primary = checkNotNull(readText(root, bitmap, "eng+rus")) { "Could not initialize label OCR" }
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
                    recoverMissingHeader(primary) { width -> readColourLabel(root, bitmap, width) }?.let { return it }
                }
                return parseImage(root, reduced, retry)
            } finally {
                if (reduced !== bitmap) reduced.recycle()
            }
        }
        return parseImage(root, bitmap, primary)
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

    private fun readText(root: File, bitmap: Bitmap, language: String, autoLayout: Boolean = false): String? {
        val api = TessBaseAPI()
        try {
            if (!api.init(root.absolutePath, language)) return null
            if (autoLayout) api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
            api.setImage(bitmap)
            return api.getUTF8Text().orEmpty()
        } finally {
            api.recycle()
        }
    }
}
