package com.niamniam.kbjy.scanner

import android.graphics.Bitmap
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer

/** Runs on a worker thread. A narrow or sideways EAN can escape the first pass. */
internal fun completeCodes(photo: Bitmap, primary: List<DetectedCode>): List<DetectedCode> {
    if (primary.any { it.product && it.usable() }) return primary
    val w = photo.width
    val h = photo.height
    val luminance = ByteArray(w * h)
    val pixels = IntArray(w)
    for (y in 0 until h) {
        photo.getPixels(pixels, 0, w, 0, y, w, 1)
        for (x in pixels.indices) {
            val color = pixels[x]
            val red = color shr 16 and 255
            val green = color shr 8 and 255
            val blue = color and 255
            luminance[y * w + x] = ((red + 2 * green + blue) / 4).toByte()
        }
    }

    fun read(bytes: ByteArray, width: Int, height: Int, format: BarcodeFormat): String? {
        val source = PlanarYUVLuminanceSource(bytes, width, height, 0, 0, width, height, false)
        val hints = mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(format), DecodeHintType.TRY_HARDER to true)
        return try {
            MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(source)), hints).text
        } catch (_: ReaderException) {
            null
        }
    }

    val ean = read(luminance, w, h, BarcodeFormat.EAN_13) ?: run {
        val rotated = ByteArray(luminance.size)
        for (y in 0 until h) for (x in 0 until w) rotated[x * h + h - y - 1] = luminance[y * w + x]
        read(rotated, h, w, BarcodeFormat.EAN_13)
    }
    return buildList {
        addAll(primary)
        if (ean != null) add(DetectedCode(Barcode.FORMAT_EAN_13, ean))
        if (primary.isEmpty()) {
            read(luminance, w, h, BarcodeFormat.QR_CODE)?.let { add(DetectedCode(Barcode.FORMAT_QR_CODE, it)) }
            if (isEmpty()) {
                read(luminance, w, h, BarcodeFormat.DATA_MATRIX)?.let {
                    add(DetectedCode(Barcode.FORMAT_DATA_MATRIX, it))
                }
            }
        }
    }
}
