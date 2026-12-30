package com.niamniam.kbjy.scanner

import android.graphics.Bitmap
import kotlin.math.floor

// Estimate the paper brightness from the 85th percentile in each tile.
// Two row passes keep the working set independent of the number of pixels.
internal fun correctLighting(
    width: Int, height: Int,
    read: (Int, IntArray) -> Unit, write: (Int, IntArray) -> Unit,
) {
    val columns = (width / 24).coerceIn(1, 24)
    val rows = (height / 24).coerceIn(1, 24)
    val histogram = Array(columns * rows) { IntArray(256) }
    val line = IntArray(width)
    fun luminance(pixel: Int) = (77 * (pixel shr 16 and 255) +
        150 * (pixel shr 8 and 255) + 29 * (pixel and 255)) shr 8
    for (y in 0 until height) {
        read(y, line)
        val offset = y * rows / height * columns
        for (x in line.indices) histogram[offset + x * columns / width][luminance(line[x])]++
    }
    val paper = IntArray(histogram.size) { i ->
        val bins = histogram[i]
        var remaining = bins.sum() * 15 / 100
        var level = 255
        while (level > 48 && remaining >= bins[level]) remaining -= bins[level--]
        level
    }
    fun interpolate(a: Int, b: Int, fraction: Double) = a + (b - a) * fraction
    val xs = DoubleArray(width) { ((it + 0.5) * columns / width - 0.5).coerceIn(0.0, columns - 1.0) }
    val background = IntArray(columns)
    for (y in 0 until height) {
        read(y, line)
        val v = ((y + 0.5) * rows / height - 0.5).coerceIn(0.0, rows - 1.0)
        val top = v.toInt() * columns
        val bottom = minOf(top + columns, paper.size - columns)
        for (i in background.indices) {
            background[i] = interpolate(paper[top + i], paper[bottom + i], v - floor(v)).toInt()
        }
        for (x in line.indices) {
            val left = xs[x].toInt()
            val right = minOf(left + 1, columns - 1)
            val white = interpolate(background[left], background[right], xs[x] - left).toInt()
            val gray = (luminance(line[x]) * 300 / white - 45).coerceIn(0, 255)
            line[x] = -0x1000000 or (gray * 0x10101)
        }
        write(y, line)
    }
}

// Takes ownership of a freshly decoded bitmap. Never writes to the original file.
internal fun Bitmap.evenLighting(): Bitmap {
    val target = if (isMutable) this else copy(Bitmap.Config.ARGB_8888, true).also { recycle() }
    correctLighting(width = target.width, height = target.height,
        read = { y, row -> target.getPixels(row, 0, row.size, 0, y, row.size, 1) },
        write = { y, row -> target.setPixels(row, 0, row.size, 0, y, row.size, 1) })
    return target
}
