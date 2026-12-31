package com.niamniam.kbjy.scanner

import com.google.zxing.ReaderException
import com.google.zxing.common.BitArray
import com.google.zxing.common.BitMatrix
import com.google.zxing.oned.EAN13Reader
import com.google.zxing.oned.EAN8Reader

// Sample parallel lines without allocating a rotated photo for each angle.
internal fun slantedEan(
    matrix: BitMatrix,
    nanoTime: () -> Long = System::nanoTime,
): String? {
    val start = nanoTime()
    val readers = listOf(EAN13Reader(), EAN8Reader())
    val slopes = intArrayOf(0, 2, -2, 4, -4, 6, -6, 8, -8, 1, -1, 3, -3, 5, -5, 7, -7)
    val seen = Array(slopes.size * 2) { mutableSetOf<String>() }
    val rows = arrayOf(BitArray(matrix.width), BitArray(matrix.height))
    val step = maxOf(4, maxOf(matrix.width, matrix.height) / 160)
    for (line in 0..(maxOf(matrix.width, matrix.height) / step * 2)) {
        val offset = (line + 1) / 2 * step * if (line % 2 == 0) 1 else -1
        for ((index, slope) in slopes.withIndex()) for (axis in 0..1) {
            if (nanoTime() - start >= 150_000_000L || Thread.currentThread().isInterrupted) return null
            val row = rows[axis]
            val cross = rows[1 - axis].size
            val center = cross / 2 + offset
            if (row.size < 67 || center !in 0 until cross) continue
            row.clear()
            var first = row.size
            var last = -1
            for (x in 0 until row.size) {
                val y = center + (x - row.size / 2) * slope / 8
                if (y !in 0 until cross) continue
                first = minOf(first, x)
                last = x
                if (if (axis == 0) matrix[x, y] else matrix[y, x]) row.set(x)
            }
            if (last - first + 1 < 67 || row.getNextSet(0) == row.size) continue
            val samples = seen[index * 2 + axis]
            directions@ for (direction in 0..1) {
                if (direction == 1) row.reverse()
                for (reader in readers) {
                    val result = try {
                        reader.decodeRow(center, row, null)
                    } catch (_: ReaderException) {
                        continue
                    }
                    // Out-of-frame padding must not count as a quiet zone.
                    val left = if (direction == 0) first else row.size - 1 - last
                    val right = if (direction == 0) last else row.size - 1 - first
                    val points = result.resultPoints
                    val margin = (points.last().x - points.first().x) * 4 / if (result.text.length == 8) 64 else 92
                    if (points.first().x - left < margin || right - points.last().x < margin) continue
                    if (!samples.add(result.text)) return result.text
                    break@directions
                }
            }
        }
    }
    return null
}
