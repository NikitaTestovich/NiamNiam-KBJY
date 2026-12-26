package com.niamniam.kbjy.scanner

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import androidx.core.graphics.createBitmap
import com.googlecode.tesseract.android.TessBaseAPI

internal fun RuledLabel.readCells(source: Bitmap, api: TessBaseAPI, size: Int): List<String> {
    val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK)
    return cells.mapIndexed { i, box ->
        val rect = Rect(box.left, box.top, box.right, box.bottom)
        val height = if (horizontal || i < 4) size else size * 2 / 3
        val width = (height * rect.width() * 5 / (rect.height() * 4)).coerceIn(1, 1800)
        val bitmap = createBitmap(width, height)
        try {
            Canvas(bitmap).drawBitmap(source, rect, Rect(0, 0, width, height), paint)
            val prepared = evenLabelLighting(bitmap, cell = true)
            val padded = createBitmap(width + 24, height + 24)
            try {
                padded.eraseColor(Color.WHITE)
                Canvas(padded).drawBitmap(prepared, 12f, 12f, null)
                api.setImage(padded)
                api.getUTF8Text().orEmpty().trim()
            } finally {
                prepared.recycle()
                padded.recycle()
            }
        } finally {
            api.clear()
            bitmap.recycle()
        }
    }
}
