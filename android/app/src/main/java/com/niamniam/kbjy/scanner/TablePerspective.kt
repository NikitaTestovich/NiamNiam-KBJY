package com.niamniam.kbjy.scanner

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import androidx.core.graphics.createBitmap
import kotlin.math.hypot
import kotlin.math.sqrt

internal data class TablePoint(val x: Double, val y: Double)

// Coordinates relative to the oriented crop, in the same order as the four crop handles.
internal data class TableQuad(val points: List<TablePoint>) {
    fun move(index: Int, dx: Double, dy: Double): TableQuad {
        val p = points[index]
        val next = points.toMutableList()
        next[index] = TablePoint((p.x + dx).coerceIn(0.0, 1.0), (p.y + dy).coerceIn(0.0, 1.0))
        return if (valid(next)) TableQuad(next) else this
    }

    fun outputSize(width: Int, height: Int): Pair<Int, Int> {
        // Retain edge resolution for mild skew. Strong convergence on long, narrow
        // strips can otherwise inflate the short dimension and stretch the digits.
        fun span(axis: Double, drift: Double): Double {
            val edge = hypot(axis, drift)
            return if (edge <= axis * 1.05) edge else axis
        }
        fun horizontal(a: TablePoint, b: TablePoint) = span((b.x - a.x) * width, (b.y - a.y) * height)
        fun vertical(a: TablePoint, b: TablePoint) = span((b.y - a.y) * height, (b.x - a.x) * width)
        val (tl, tr, bl, br) = points
        val w = maxOf(horizontal(tl, tr), horizontal(bl, br))
        val h = maxOf(vertical(tl, bl), vertical(tr, br))
        val scale = minOf(1.0, 4096 / maxOf(w, h), sqrt(6291456.0 / (w * h)))
        return (w * scale).toInt().coerceAtLeast(1) to (h * scale).toInt().coerceAtLeast(1)
    }

    companion object {
        val Full = TableQuad(listOf(TablePoint(0.0, 0.0), TablePoint(1.0, 0.0),
            TablePoint(0.0, 1.0), TablePoint(1.0, 1.0)))

        private fun valid(p: List<TablePoint>): Boolean {
            val (tl, tr, bl, br) = p
            if (minOf(tr.x - tl.x, br.x - bl.x, bl.y - tl.y, br.y - tr.y) < .08) return false
            // Consistent winding excludes crossed edges and near-collinear corners.
            val ring = listOf(tl, tr, br, bl)
            return ring.indices.all { i ->
                val a = ring[i]
                val b = ring[(i + 1) % 4]
                val c = ring[(i + 2) % 4]
                (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x) >= .02
            }
        }
    }
}

internal fun Bitmap.rectifyTable(quad: TableQuad): Bitmap {
    if (quad == TableQuad.Full) return this
    val (w, h) = quad.outputSize(width, height)
    val src = FloatArray(8)
    quad.points.forEachIndexed { index, p ->
        src[2 * index] = (p.x * width).toFloat()
        src[2 * index + 1] = (p.y * height).toFloat()
    }
    val dst = floatArrayOf(0f, 0f, w.toFloat(), 0f, 0f, h.toFloat(), w.toFloat(), h.toFloat())
    val transform = Matrix()
    check(transform.setPolyToPoly(src, 0, dst, 0, 4))
    val output = createBitmap(w, h)
    val canvas = Canvas(output)
    canvas.drawColor(Color.WHITE)
    canvas.drawBitmap(this, transform, Paint(Paint.FILTER_BITMAP_FLAG))
    return output
}
