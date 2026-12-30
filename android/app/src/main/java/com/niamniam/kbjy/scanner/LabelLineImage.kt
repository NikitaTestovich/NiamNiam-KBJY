package com.niamniam.kbjy.scanner

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import androidx.core.graphics.createBitmap
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File

// Keep only the coordinates. The native iterator must be released before its OCR session.
internal data class NutritionLines(val anchors: List<Rect> = emptyList(), val macros: Rect? = null)

internal fun nutritionLines(api: TessBaseAPI): NutritionLines {
    val iterator = api.resultIterator ?: return NutritionLines()
    val level = TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE
    try {
        iterator.begin()
        val bounds = mutableListOf<Rect>()
        val macros = mutableListOf<Rect>()
        do {
            val text = iterator.getUTF8Text(level).orEmpty().lowercase()
            if ("пищев" in text || "ккал" in text) {
                val rect = iterator.getBoundingRect(level)
                if (!rect.isEmpty) bounds += rect
            } else if ("белки" in text && "жиры" in text) {
                val rect = iterator.getBoundingRect(level)
                if (!rect.isEmpty) macros += rect
            }
        } while (bounds.size <= 2 && iterator.next(level))
        return NutritionLines(bounds, macros.singleOrNull()?.takeIf {
            bounds.size == 2 && it.top > bounds.first().top && it.bottom < bounds.last().bottom
        })
    } finally {
        iterator.delete()
    }
}

private fun TessBaseAPI.readLine(source: Bitmap, rect: Rect, height: Int, ratio: Double): String {
    val w = (height * rect.width() * ratio / rect.height()).toInt().coerceIn(1, 3200)
    val target = createBitmap(w + 24, height + 24)
    return try {
        target.eraseColor(Color.WHITE)
        Canvas(target).drawBitmap(source, rect, Rect(12, 12, 12 + w, 12 + height), Paint(Paint.FILTER_BITMAP_FLAG))
        setImage(target)
        getUTF8Text().orEmpty().trim()
    } finally {
        clear()
        target.recycle()
    }
}

internal fun fatDigitBounds(api: TessBaseAPI): Rect? {
    val line = readTableLines(api).singleOrNull { ambiguousFat.matches(it.text.trim().lowercase()) } ?: return null
    val iterator = api.resultIterator ?: return null
    val level = TessBaseAPI.PageIteratorLevel.RIL_SYMBOL
    val letters = StringBuilder()
    val boxes = mutableListOf<Rect>()
    try {
        iterator.begin()
        do {
            val rect = iterator.getBoundingRect(level)
            if (rect.centerY() !in line.top until line.bottom) continue
            val symbol = iterator.getUTF8Text(level).orEmpty().lowercase()
            if (symbol.length != 1 || rect.isEmpty || boxes.size == 6) return null
            letters.append(symbol)
            boxes += rect
        } while (iterator.next(level))
    } finally {
        iterator.delete()
    }
    if (letters.toString() != "жирызг") return null
    val digit = boxes[4]
    return digit.takeIf { it.left > boxes[3].right && it.right < boxes[5].left }
}

internal fun ParsedLabel.readFatDigit(root: File, source: Bitmap, digit: Rect): ParsedLabel {
    val api = TessBaseAPI()
    try {
        if (!api.init(root.absolutePath, "rus")) return this
        // Keep the alphabet enabled so a letter can still veto either reading.
        api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_CHAR)
        val first = api.readLine(source, digit, height = 48, ratio = 1.0)
        if (first != "3") return this
        return confirmFatDigit(first, api.readLine(source, digit, height = 80, ratio = 1.0))
    } finally {
        api.recycle()
    }
}

internal fun readDrinkRow(root: File, source: Bitmap, row: Rect): String {
    val api = TessBaseAPI()
    try {
        if (!api.init(root.absolutePath, "eng+rus")) return ""
        api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_LINE)
        return api.readLine(source, row, height = 72, ratio = 1.0)
    } finally {
        api.recycle()
    }
}

internal fun ParsedLabel.readDrinkDecimals(
    root: File, source: Bitmap, volume: Int, words: List<TableLine>, retry: String,
): ParsedLabel {
    val api = TessBaseAPI()
    try {
        if (!api.init(root.absolutePath, "eng")) return this
        api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_LINE)
        return confirmDrinkDecimals(volume, words, retry) { cell, height ->
            val rect = Rect(cell.left, cell.top, cell.right, cell.bottom)
            api.readLine(source, rect, height, ratio = if (height == 84) 1.6 else 1.4)
        }
    } finally {
        api.recycle()
    }
}

internal fun readNutritionLines(root: File, source: Bitmap, lines: List<Rect>): String {
    if (lines.size != 2 || lines[0].top >= lines[1].top) return ""
    val api = TessBaseAPI()
    try {
        if (!api.init(root.absolutePath, "rus")) return ""
        fun read(wide: Boolean): String {
            val height = if (wide) 72 else 56
            api.setPageSegMode(if (wide) TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK else TessBaseAPI.PageSegMode.PSM_SINGLE_LINE)
            return lines.joinToString("\n") { rect ->
                api.readLine(source, rect, height, if (wide) 1.4 else 1.0)
            }
        }
        val first = read(wide = false)
        return if (lineCandidate(first, requireTitle = false) != null) first else read(wide = true)
    } finally {
        api.recycle()
    }
}
