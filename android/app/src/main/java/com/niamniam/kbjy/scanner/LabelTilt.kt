package com.niamniam.kbjy.scanner

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import kotlin.math.*

// Score horizontal alignment of dark stroke starts, independent of the text language.
internal fun labelTilt(width: Int, height: Int, read: (Int, IntArray) -> Unit): Double {
    if (width !in 120..640 || height !in 48..640) return 0.0
    val previous = IntArray(width)
    val pixels = IntArray(width)
    val points = IntArray(24000)
    var count = 0
    for (y in 0 until height) {
        read(y, pixels)
        for (x in pixels.indices) {
            val p = pixels[x]
            val gray = ((p shr 16 and 255) + 2 * (p shr 8 and 255) + (p and 255)) / 4
            if (previous[x] - gray > 36) {
                if (count == points.size) return 0.0
                points[count++] = y * width + x
            }
            previous[x] = gray
        }
    }
    if (count < width / 2) return 0.0
    val bins = IntArray(height + width)
    fun score(angle: Double, requireRows: Boolean = false): Long {
        bins.fill(0)
        val slope = tan(Math.toRadians(angle))
        for (i in 0 until count) {
            val x = points[i] % width - width / 2
            val y = points[i] / width - (x * slope).roundToInt() + width / 2
            bins[y]++
        }
        // Require several separate rows rather than a single package edge.
        var peaks = 0
        var last = -6
        var sum = 0L
        for (i in 1 until bins.lastIndex) {
            val support = bins[i - 1] + bins[i] + bins[i + 1]
            if (support >= width / 9 && i - last >= 6) {
                peaks++
                last = i
            }
            sum += bins[i].toLong() * support
        }
        return if (!requireRows || peaks >= 3) sum else 0L
    }
    val level = score(0.0)
    var best = level
    var angle = 0.0
    for (step in -40..40) {
        val candidate = step * 0.25
        val score = score(candidate)
        if (score > best) {
            best = score
            angle = candidate
        }
    }
    return if (abs(angle) in 1.0..9.75 && best > level * 1.25 && score(angle, requireRows = true) > 0) angle else 0.0
}

internal fun Bitmap.detectLabelTilt(): Double {
    val ratio = minOf(1.0, 640.0 / maxOf(width, height))
    val small = scale(maxOf(1, (width * ratio).roundToInt()), maxOf(1, (height * ratio).roundToInt()))
    return try {
        labelTilt(small.width, small.height) { y, row -> small.getPixels(row, 0, row.size, 0, y, row.size, 1) }
    } finally {
        if (small !== this) small.recycle()
    }
}

// Fit all four corners, keeping the decoded image within the existing pixel budget.
internal fun Bitmap.straightenLabel(angle: Double): Bitmap {
    if (angle == 0.0) return this
    require(angle in -10.0..10.0)
    val radians = Math.toRadians(abs(angle))
    val w = width * cos(radians) + height * sin(radians)
    val h = height * cos(radians) + width * sin(radians)
    val factor = minOf(1.0, 4096 / maxOf(w, h), sqrt(6291456.0 / (w * h)))
    val output = createBitmap(maxOf(1, (w * factor).toInt()), maxOf(1, (h * factor).toInt()))
    Canvas(output).apply {
        drawColor(Color.WHITE)
        translate(output.width / 2f, output.height / 2f)
        scale(factor.toFloat(), factor.toFloat())
        rotate(-angle.toFloat())
        drawBitmap(this@straightenLabel, -this@straightenLabel.width / 2f, -this@straightenLabel.height / 2f,
            Paint(Paint.FILTER_BITMAP_FLAG))
    }
    return output
}
