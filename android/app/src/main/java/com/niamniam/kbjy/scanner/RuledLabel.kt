package com.niamniam.kbjy.scanner

import kotlin.math.abs

internal sealed interface DetectedLabelGrid
internal data class LabelCell(val left: Int, val top: Int, val right: Int, val bottom: Int)
internal data class RuledLabel(val horizontal: Boolean, val cells: List<LabelCell>) : DetectedLabelGrid

// Vote once per scan line for each dark ridge, allowing a small tilt. Work is bounded
// by 96 samples across the label, regardless of the resolution of the original photo.
internal fun ruledLabel(width: Int, height: Int, gray: ByteArray): RuledLabel? {
    if (width < height || height < 150 || width > height * 3) return null
    val gap = width * 18 / 1000
    fun rules(vertical: Boolean, from: Int, until: Int, minimum: Int): List<Int> {
        val n = if (vertical) width else height
        val step = if (vertical) 1 else width
        val stride = if (vertical) width else 1
        val votes = IntArray(n)
        val radius = gap / 2
        for (i in 0 until 96) {
            val offset = (from + (until - from) * i / 96) * stride
            var last = -1
            for (p in gap until n - gap) {
                val at = offset + step * p
                val center = (gray[at].toInt() and 255) + 20
                if ((gray[at - step * gap].toInt() and 255) <= center ||
                    (gray[at + step * gap].toInt() and 255) <= center) continue
                for (j in maxOf(last + 1, p - radius)..p + radius) votes[j]++
                last = p + radius
            }
        }
        val peaks = mutableListOf<Int>()
        var p = 0
        while (p < n) {
            if (votes[p] < minimum) {
                p++
                continue
            }
            val first = p
            while (p < n && votes[p] >= minimum) p++
            val middle = (first + p - 1) / 2
            if (peaks.isEmpty() || middle - peaks.last() > gap * 2) peaks.add(middle)
            else if (votes[middle] > votes[peaks.last()]) peaks[peaks.lastIndex] = middle
        }
        return peaks
    }

    val rows = rules(false, width / 20, width * 19 / 20, 70)
    if (rows.size < 4) return null
    val pad = gap
    val cells = mutableListOf<LabelCell>()
    if (rows.size == 4) {
        if (rows.first() > height / 6 || rows.last() < height * 5 / 6) return null
        val columns = rules(true, rows[1] + pad, rows[2] - pad, 85)
            .filter { it in width / 8..width * 7 / 8 }
        if (columns.size != 2) return null
        val left = width / 24
        val right = width - left
        cells.add(LabelCell(left, rows[0] + pad, right, rows[1] - pad))
        for ((x, end) in listOf(left - pad, columns[0], columns[1], right + pad).zipWithNext()) {
            cells.add(LabelCell(x + pad, rows[1] + pad, end - pad, rows[2] - pad))
        }
        cells.add(LabelCell(left, rows[2] + pad, right, rows[3] - pad))
    } else {
        val divider = rules(true, height / 20, height * 19 / 20, 76)
            .filter { it in width / 6..width * 5 / 6 }.singleOrNull() ?: return null
        if (divider !in width * 4 / 10..width * 3 / 4) return null
        val boundaries = rules(false, divider + pad, width * 19 / 20, 69)
        if (boundaries.size !in 6..11 || boundaries.first() > height / 6 ||
            boundaries.last() < height * 5 / 6) return null
        val leftRules = rules(false, width / 10, divider - pad, 64)
        for ((top, bottom) in boundaries.zipWithNext()) {
            fun nearby(y: Int) = leftRules.minByOrNull { abs(it - y) }
                ?.takeIf { abs(it - y) < (bottom - top) / 3 } ?: y
            cells.add(LabelCell(width / 25, nearby(top) + pad / 2, divider - pad, nearby(bottom) - pad / 2))
            cells.add(LabelCell(divider + pad, top + pad / 2, width * 11 / 12, bottom - pad / 2))
        }
    }
    if (cells.any { it.right - it.left < width / 10 || it.bottom - it.top < gap }) return null
    return RuledLabel(rows.size == 4, cells)
}
