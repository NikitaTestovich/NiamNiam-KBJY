package com.niamniam.kbjy.scanner

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale

internal class LabelGridImage private constructor(
    private val width: Int,
    private val gray: ByteArray,
    private val grid: LabelGrid,
) : DetectedLabelGrid {
    companion object {
        fun detect(source: Bitmap): DetectedLabelGrid? {
            val w = source.width
            val h = source.height
            if (w < h || h < 96) return null
            val gray = ByteArray(w * h)
            val row = IntArray(w)
            var dark = 0
            for (y in 0 until h) {
                source.getPixels(row, 0, w, 0, y, w, 1)
                for (x in row.indices) {
                    val pixel = row[x]
                    val value = (Color.red(pixel) + 2 * Color.green(pixel) + Color.blue(pixel)) / 4
                    gray[y * w + x] = value.toByte()
                    if (value < 80) dark++
                }
            }
            if (dark < gray.size * .6) return ruledLabel(w, h, gray)
            return lightGrid(w, h, gray)?.let { LabelGridImage(w, gray, it) }
        }
    }

    // Extract the cells separately. A value can only be associated with the name on the same row.
    fun read(scale: Int, recognize: (Bitmap, Boolean) -> String): String {
        fun text(xs: IntRange, ys: IntRange, block: Boolean): String {
            val margin = 12
            val threshold = if (ys == grid.rows.first()) 425 else 350
            val target = createBitmap(xs.count() + margin * 2, ys.count() + margin * 2)
            target.eraseColor(Color.WHITE)
            val row = IntArray(xs.count())
            for (y in ys) {
                for (x in xs) {
                    val tone = (threshold - 8 * (gray[y * width + x].toInt() and 255)).coerceIn(0, 255)
                    row[x - xs.first] = Color.rgb(tone, tone, tone)
                }
                target.setPixels(row, 0, row.size, margin, y - ys.first + margin, row.size, 1)
            }
            // Read the full-width header at lower resolution than individual cells.
            val percent = if (ys == grid.rows.first()) (scale * .42).toInt().coerceAtLeast(33) else scale
            val reduced = target.scale(maxOf(1, target.width * percent / 80), maxOf(1, target.height * percent / 100))
            return try {
                recognize(reduced, block).trim()
            } finally {
                if (reduced !== target) reduced.recycle()
                target.recycle()
            }
        }
        return grid.rows.mapIndexed { i, ys ->
            if (i == 0) text(grid.names.first..grid.values.last, ys, false)
            else {
                val block = i == grid.rows.lastIndex
                val name = text(grid.names, ys, block).replace('\n', ' ')
                val raw = text(grid.values, ys, block).replace('\n', ' ')
                val value = if (!block && damagedUnit.matches(raw)) {
                    // A sloping divider can touch the bottom of the unit. Require the exact same digits.
                    val inset = ys.first..(ys.last - ys.count() / 10)
                    val retry = text(grid.values, inset, false)
                    if (retry.matches(gramValue) && retry.substringBefore('г').trim() == raw.substringBefore(':')) retry else raw
                } else raw
                "$name $value"
            }
        }.joinToString("\n")
    }
}

private val damagedUnit = Regex("""\d+(?:[.,]\d+)?:[^\d]*""")
private val gramValue = Regex("""\d+(?:[.,]\d+)? *г""")
