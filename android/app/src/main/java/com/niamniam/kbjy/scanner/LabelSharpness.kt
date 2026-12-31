package com.niamniam.kbjy.scanner

// Compare the same scene twice. Ignore borders, weak sensor noise and extreme highlights.
internal fun labelSharpness(pixels: IntArray, width: Int, height: Int): Double {
    require(width > 0 && height > 0 && pixels.size == width * height)
    fun luminance(i: Int): Int {
        val rgb = pixels[i]
        return (77 * (rgb shr 16 and 255) + 150 * (rgb shr 8 and 255) + 29 * (rgb and 255)) shr 8
    }
    val dx = maxOf(1, width / 6)
    val dy = maxOf(1, height / 6)
    var energy = 0L
    var count = 0
    for (y in dy until height - dy) for (x in dx until width - dx) {
        val i = y * width + x
        val laplacian = 4 * luminance(i) - luminance(i - 1) - luminance(i + 1) -
            luminance(i - width) - luminance(i + width)
        val edge = (kotlin.math.abs(laplacian) - 24).coerceIn(0, 255)
        energy += edge * edge
        count++
    }
    return energy.toDouble() / maxOf(1, count)
}
