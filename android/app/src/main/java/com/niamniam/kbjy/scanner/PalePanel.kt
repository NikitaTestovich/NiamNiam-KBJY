package com.niamniam.kbjy.scanner

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

// A blue panel with three light rows and a dark energy pair underneath.
// Follow the lower edge instead of rotating the whole cylindrical package.
internal data class PalePanel(val left: Int, val bottom: IntArray, val rowHeight: Int, val clearProtein: Boolean)

internal fun palePanel(w: Int, h: Int, pixels: IntArray): PalePanel? {
    fun blue(x: Int, y: Int): Boolean {
        val p = pixels[y * w + x]
        val red = (p shr 16) and 255
        return red > 95 && (p and 255) - red >= 16
    }
    fun span(size: Int, matches: (Int) -> Boolean): IntRange {
        var best = IntRange.EMPTY
        var start = 0
        for (i in 0 until size) {
            if (!matches(i)) start = i + 1
            if (i - start > best.last - best.first) best = start..i
        }
        return best
    }
    val rows = span(h) { y -> (0 until w).count { blue(it, y) } > w * .55 }
    if (rows.count() < 24) return null
    val cols = span(w) { x -> rows.count { blue(x, it) } > rows.count() * .55 }
    val width = cols.count()
    if (width < maxOf(120, w / 2)) return null
    val mid = (rows.first + rows.last) / 2
    val radius = width / 26
    val sections = listOf(2, 5, 8).map { part ->
        val x = cols.first + width * part / 10
        fun inside(y: Int) = (x - radius until x + radius).count { blue(it, y) } >= radius
        // One light scan line may be part of a letter or a row divider.
        val top = (mid downTo 0).firstOrNull { !inside(it) && (it == 0 || !inside(it - 1)) }?.plus(1) ?: return null
        val end = (mid until h).firstOrNull { !inside(it) && (it == h - 1 || !inside(it + 1)) } ?: return null
        top until end
    }
    val height = sections[1].count()
    if (height < 48 || sections.any { abs(it.count() - height) > height / 8 }) return null
    // Quadratic interpolation through the three equally spaced samples.
    val (left, centre, right) = sections.map { it.last + 1 }
    val bottom = IntArray(width) { x ->
        val t = (x.toDouble() / width - .5) / .3
        (centre + t * (right - left) / 2 + t * t * (left + right - 2 * centre) / 2).roundToInt()
    }
    val rowHeight = height / 3
    if (bottom.any { it < 3 * rowHeight || it + rowHeight + rowHeight / 4 > h }) return null
    // The space before the amounts must be blank. A second column or a clipped
    // leading digit can otherwise leave a credible number on the right.
    var clearProtein = true
    for (x in width / 3..width * 85 / 100) {
        for (line in 1..3) {
            val top = bottom[x] - line * rowHeight
            var low = 255
            var high = 0
            for (dy in rowHeight / 7 until rowHeight - rowHeight / 7) {
                val green = (pixels[(top + dy) * w + cols.first + x] shr 8) and 255
                low = minOf(low, green)
                high = maxOf(high, green)
            }
            if (line == 3) {
                if (high - low >= 30) clearProtein = false
            } else if (high - low >= 24) return null
        }
    }
    return PalePanel(cols.first, bottom, rowHeight, clearProtein)
}

// Invert the light print relative to the background of each narrow strip.
private fun lightInk(data: IntArray, width: Int, height: Int, threshold: Int) {
    for (x in 0 until width step 8) {
        val end = minOf(x + 8, width)
        val tones = IntArray((end - x) * height)
        var n = 0
        for (y in 0 until height) for (i in x until end) tones[n++] = data[y * width + i]
        tones.sort()
        val background = tones[(tones.size - 1) / 4]
        for (y in 0 until height) for (i in x until end) {
            val index = y * width + i
            val tone = (255 - 12 * (data[index] - background - threshold)).coerceIn(0, 255)
            data[index] = Color.rgb(tone, tone, tone)
        }
    }
}

internal fun readPalePanel(root: File, source: Bitmap): ParsedLabel? {
    val pixels = IntArray(source.width * source.height)
    source.getPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
    val (left, bottom, row, clearProtein) = palePanel(source.width, source.height, pixels) ?: return null
    val width = bottom.size
    val api = TessBaseAPI()
    try {
        if (!api.init(root.absolutePath, "rus")) return null
        fun recognize(cell: Bitmap, scale: Int, stretch: Int, unit: Boolean = false): String {
            api.setPageSegMode(if (unit) TessBaseAPI.PageSegMode.PSM_SINGLE_CHAR else TessBaseAPI.PageSegMode.PSM_SINGLE_LINE)
            val large = try { cell.scale(cell.width * scale * stretch / 100, cell.height * scale) } finally { cell.recycle() }
            val padded = createBitmap(large.width + 24, large.height + 24)
            try {
                padded.eraseColor(Color.WHITE)
                Canvas(padded).drawBitmap(large, 12f, 12f, null)
                api.setImage(padded)
                return api.getUTF8Text().orEmpty().trim()
            } finally {
                api.clear()
                padded.recycle()
                large.recycle()
            }
        }
        fun read(line: Int, start: Int, w: Int, scale: Int, stretch: Int, title: Boolean = false): String {
            if (line == 0 && !clearProtein) return ""
            val energy = line == 3
            val inset = if (energy) 0 else row / 7
            val h = row - 2 * inset
            val data = IntArray(w * h)
            for (x in 0 until w) {
                val top = bottom[start + x] + (line - 3) * row + if (energy) row / 4 else inset
                for (y in 0 until h) {
                    val pixel = pixels[(top + y) * source.width + left + start + x]
                    data[y * w + x] = when {
                        energy -> Color.red(pixel).let { Color.rgb(it, it, it) }
                        line == 0 && title -> Color.blue(pixel)
                        else -> Color.green(pixel)
                    }
                }
            }
            if (!energy) {
                val threshold = if (title) 6 else 4
                lightInk(data, w, h, if (line == 0) threshold + 5 else threshold)
            }
            if (line == 0 && !title) {
                // A faint "г" touching the edge can be read as a trailing 9.
                // Only split across a clear gap and read the letter independently.
                val cut = w * 3 / 4
                val unitWidth = w - cut - inset
                val pad = if (stretch == 90) 2 else 3
                if (unitWidth < 4 || h <= 2 * pad) return ""
                for (y in 0 until h) for (x in cut - 1..cut + 1) {
                    if (Color.green(data[y * w + x]) < 192) return ""
                }
                val unit = Bitmap.createBitmap(data, pad * w + cut, w, unitWidth, h - 2 * pad, Bitmap.Config.ARGB_8888)
                val letter = recognize(unit, scale, 180, unit = true)
                if (!letter.equals("г", ignoreCase = true)) return ""
                val number = Bitmap.createBitmap(data, 0, w, cut, h, Bitmap.Config.ARGB_8888)
                return recognize(number, scale, stretch) + " " + letter
            }
            return recognize(Bitmap.createBitmap(data, w, h, Bitmap.Config.ARGB_8888), scale, stretch)
        }
        fun energy(scale: Int) = read(3, width * 3 / 5, width - width * 3 / 5 - 2, scale, 125)
        val numbers = width * 85 / 100
        return confirmPalePanel(energy(2), energy(3),
            name = { read(it, width / 50, width * 30 / 100, 3, 100, title = true) },
            amount = { line, stretch -> read(line, numbers, width - numbers - 2, 3, stretch * 10) })
    } finally {
        api.recycle()
    }
}
