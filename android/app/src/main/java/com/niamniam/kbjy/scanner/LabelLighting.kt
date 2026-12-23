package com.niamniam.kbjy.scanner

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.createBitmap

// Remove slow changes in brightness while preserving small dark strokes on a shaded label.
// Rolling column sums keep the cost linear in the pixel count regardless of the window size.
internal fun evenLabelLighting(
    source: Bitmap,
    redChannelOnly: Boolean = false,
    cell: Boolean = false,
): Bitmap {
    val width = source.width
    val height = source.height
    // Each isolated cell has its own background. Keep pale packaging and the white
    // border close in brightness so the OCR engine does not read the border as ink.
    val radius = maxOf(8, if (cell) height / 5 else maxOf(width, height) / 70)
    val grey = ByteArray(width * height)
    val row = IntArray(width)
    for (y in 0 until height) {
        source.getPixels(row, 0, width, 0, y, width, 1)
        for (x in row.indices) {
            val color = row[x]
            val intensity = if (redChannelOnly) Color.red(color)
                else (Color.red(color) + 2 * Color.green(color) + Color.blue(color)) / 4
            grey[y * width + x] = intensity.toByte()
        }
    }

    val columns = IntArray(width)
    fun updateRow(y: Int, sign: Int) {
        for (x in columns.indices) columns[x] += sign * (grey[y * width + x].toInt() and 255)
    }
    for (y in 0 until minOf(radius, height)) updateRow(y, 1)

    val result = createBitmap(width, height)
    for (y in 0 until height) {
        if (y + radius < height) updateRow(y + radius, 1)
        if (y > radius) updateRow(y - radius - 1, -1)
        val rows = minOf(height, y + radius + 1) - maxOf(0, y - radius)
        var sum = 0
        for (x in 0 until minOf(radius, width)) sum += columns[x]
        for (x in columns.indices) {
            if (x + radius < width) sum += columns[x + radius]
            if (x > radius) sum -= columns[x - radius - 1]
            val count = rows * (minOf(width, x + radius + 1) - maxOf(0, x - radius))
            val delta = (grey[y * width + x].toInt() and 255) - sum / count
            val tone = (if (cell) 255 + 6 * (delta + 7) else 193 + 4 * delta).coerceIn(0, 255)
            row[x] = Color.rgb(tone, tone, tone)
        }
        result.setPixels(row, 0, width, 0, y, width, 1)
    }
    return result
}
