package com.niamniam.kbjy.scanner

import kotlin.math.abs

internal enum class PhotoWarning { DARK, GLARE, SOFT }

// A conservative hint for the preview. Neither reject a shot nor infer any nutrient here.
// Check both axes so that sparse print on very light or dark packaging stays usable.
internal fun labelQuality(width: Int, height: Int, readRow: (Int, IntArray) -> Unit): PhotoWarning? {
    if (width < 32 || height < 32) return null
    val pixels = IntArray(width)
    val previous = IntArray(width)
    val count = width * height
    var dark = 0
    var bright = 0
    var edges = 0
    for (y in 0 until height) {
        readRow(y, pixels)
        var left = 0
        for (x in pixels.indices) {
            val rgb = pixels[x]
            val tone = (77 * (rgb ushr 16 and 255) + 150 * (rgb ushr 8 and 255) + 29 * (rgb and 255)) ushr 8
            if (tone < 40) dark++
            if (tone >= 245) bright++
            if ((x > 0 && abs(tone - left) >= 32) || (y > 0 && abs(tone - previous[x]) >= 32)) {
                edges++
            }
            previous[x] = tone
            left = tone
        }
        // One strong transition per 400 pixels is enough to withhold the hint.
        if (edges * 400 >= count) return null
    }
    return when {
        bright >= count * 0.88 -> PhotoWarning.GLARE
        dark >= count * 0.88 -> PhotoWarning.DARK
        else -> PhotoWarning.SOFT
    }
}
