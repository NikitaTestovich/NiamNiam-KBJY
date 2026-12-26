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
internal fun nutritionLines(api: TessBaseAPI): List<Rect> {
    val iterator = api.resultIterator ?: return emptyList()
    val level = TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE
    try {
        iterator.begin()
        val bounds = mutableListOf<Rect>()
        do {
            val text = iterator.getUTF8Text(level).orEmpty().lowercase()
            if ("пищев" in text || "ккал" in text) {
                val rect = iterator.getBoundingRect(level)
                if (!rect.isEmpty) bounds += rect
            }
        } while (bounds.size <= 2 && iterator.next(level))
        return bounds
    } finally {
        iterator.delete()
    }
}

internal fun readNutritionLines(root: File, source: Bitmap, lines: List<Rect>): String {
    if (lines.size != 2 || lines[0].top >= lines[1].top) return ""
    val api = TessBaseAPI()
    try {
        if (!api.init(root.absolutePath, "rus")) return ""
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        fun read(wide: Boolean): String {
            val height = if (wide) 72 else 56
            api.setPageSegMode(if (wide) TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK else TessBaseAPI.PageSegMode.PSM_SINGLE_LINE)
            return lines.joinToString("\n") { rect ->
                val ratio = if (wide) 1.4 else 1.0
                val w = (height * rect.width() * ratio / rect.height()).toInt().coerceIn(1, 3200)
                val target = createBitmap(w + 24, height + 24)
                try {
                    target.eraseColor(Color.WHITE)
                    Canvas(target).drawBitmap(source, rect, Rect(12, 12, 12 + w, 12 + height), paint)
                    api.setImage(target)
                    api.getUTF8Text().orEmpty().trim()
                } finally {
                    api.clear()
                    target.recycle()
                }
            }
        }
        val first = read(wide = false)
        return if (lineCandidate(first, requireTitle = false) != null) first else read(wide = true)
    } finally {
        api.recycle()
    }
}
