package com.niamniam.kbjy.scanner

import android.graphics.Bitmap
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.oned.EAN13Reader
import com.google.zxing.common.BitArray
import com.google.zxing.NotFoundException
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
            ?: readStripedEan(luminance, w, h)
            ?: readStripedEan(rotated, h, w)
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

// A single scan line through glare or a damaged bar can yield a different valid checksum.
// Average three adjacent rows and require the same digits on two disjoint strips.
private fun readStripedEan(bytes: ByteArray, width: Int, height: Int): String? {
    if (width < 95 || height < 6) return null
    val reader = EAN13Reader()
    val seen = mutableSetOf<String>()
    val stride = maxOf(3, height / 512)
    val pixels = ByteArray(width)
    for (scale in if (width >= 4 * 95) listOf(1, 4) else listOf(1)) {
        seen.clear()
        val size = width / scale
        val binarizer = HybridBinarizer(PlanarYUVLuminanceSource(pixels, size, 1, 0, 0, size, 1, false))
        var bits = BitArray(size)
        for (y in 0..(height - 3) step stride) {
            var offset = y * width
            for (x in 0 until size) {
                var sum = 0
                repeat(scale) {
                    sum += (bytes[offset].toInt() and 255) + (bytes[offset + width].toInt() and 255) +
                        (bytes[offset + 2 * width].toInt() and 255)
                    offset++
                }
                pixels[x] = (sum / (scale * 3)).toByte()
            }
            bits = try {
                binarizer.getBlackRow(0, bits)
            } catch (_: NotFoundException) {
                continue
            }
            for (direction in 0..1) {
                if (direction == 1) bits.reverse()
                val code = try {
                    reader.decodeRow(0, bits, null).text
                } catch (_: ReaderException) {
                    continue
                }
                if (!seen.add(code)) return code
                break
            }
        }
    }
    return null
}
