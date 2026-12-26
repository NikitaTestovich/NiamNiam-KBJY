package com.niamniam.kbjy.scanner

import kotlin.math.ceil
import kotlin.math.floor

internal data class PreviewRect(val left: Double, val top: Double, val width: Double, val height: Double) {
    fun fractionX(x: Double) = ((x - left) / width).coerceIn(0.0, 1.0)
    fun fractionY(y: Double) = ((y - top) / height).coerceIn(0.0, 1.0)
}

internal fun previewRect(width: Int, height: Int, imageWidth: Int, imageHeight: Int): PreviewRect {
    require(minOf(width, height, imageWidth, imageHeight) > 0)
    val ratio = minOf(width.toDouble() / imageWidth, height.toDouble() / imageHeight)
    val w = imageWidth * ratio
    val h = imageHeight * ratio
    return PreviewRect((width - w) / 2, (height - h) / 2, w, h)
}

// Half-open bounds in the stored, unrotated camera image.
internal data class PixelCrop(val left: Int, val top: Int, val right: Int, val bottom: Int)

internal data class CropBox(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    init {
        require(left >= 0 && left < right && right <= 1)
        require(top >= 0 && top < bottom && bottom <= 1)
    }

    fun clockwise() = CropBox(1 - bottom, left, 1 - top, right)
    private fun transpose() = CropBox(top, left, bottom, right)
    private fun mirror() = CropBox(1 - right, top, 1 - left, bottom)

    // Undo user turns before reversing EXIF. The preview has already applied both.
    fun originalPixels(width: Int, height: Int, exif: Int, turns: Int): PixelCrop? {
        if (photoSampleSize(width, height) == null) return null
        var box = this
        repeat((-turns).mod(4)) { box = box.clockwise() }
        val original = when (exif) {
            2 -> box.mirror()
            3 -> box.clockwise().clockwise()
            4 -> box.transpose().mirror().transpose()
            5 -> box.transpose()
            6 -> box.mirror().transpose()
            7 -> box.clockwise().clockwise().transpose()
            8 -> box.clockwise()
            else -> box
        }
        val x0 = floor(original.left * width).toInt()
        val y0 = floor(original.top * height).toInt()
        val x1 = ceil(original.right * width).toInt()
        val y1 = ceil(original.bottom * height).toInt()
        if (x1 - x0 < 32 || y1 - y0 < 32) return null
        return PixelCrop(x0, y0, x1, y1)
    }

    companion object {
        val Full = CropBox(0.0, 0.0, 1.0, 1.0)
    }
}
