package com.niamniam.kbjy.scanner

import android.graphics.Bitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.oned.EAN13Reader
import com.google.zxing.common.BitArray
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.NotFoundException
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.ExecutionException

/** Runs on a worker thread. A narrow or sideways EAN can escape the first pass. */
internal fun completeCodes(
    photo: Bitmap, primary: List<DetectedCode>, primaryScanner: BarcodeScanner? = null,
): List<DetectedCode> {
    val hasProduct = primary.any { it.product && it.usable() }
    val hasQr = primary.any { it.format == Barcode.FORMAT_QR_CODE && it.usable() }
    if (hasProduct && hasQr) return primary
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

    fun read(image: BinaryBitmap, format: BarcodeFormat): String? {
        val hints = mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(format), DecodeHintType.TRY_HARDER to true)
        return try {
            MultiFormatReader().decode(image, hints).text
        } catch (_: ReaderException) {
            null
        }
    }

    val source = PlanarYUVLuminanceSource(luminance, w, h, 0, 0, w, h, false)
    val image = BinaryBitmap(HybridBinarizer(source))
    val ean = if (hasProduct) null else read(image, BarcodeFormat.EAN_13) ?: run {
        val rotated = ByteArray(luminance.size)
        for (y in 0 until h) for (x in 0 until w) rotated[x * h + h - y - 1] = luminance[y * w + x]
        val sideways = BinaryBitmap(HybridBinarizer(PlanarYUVLuminanceSource(rotated, h, w, 0, 0, h, w, false)))
        read(sideways, BarcodeFormat.EAN_13)
            ?: readStripedEan(luminance, w, h)
            ?: readStripedEan(rotated, h, w)
            ?: readShadedEan(image)
            ?: readShadedEan(sideways)
            ?: if (minOf(w, h) >= 40) slantedEan(image.blackMatrix) else null
    }
    return buildList {
        addAll(primary)
        if (ean != null) add(DetectedCode(if (ean.length == 8) Barcode.FORMAT_EAN_8 else Barcode.FORMAT_EAN_13, ean))
        if (!hasQr && (hasProduct || primary.none { it.usable() })) {
            // Once a product is known, only try the inexpensive whole-frame QR pass.
            val qr = read(BinaryBitmap(GlobalHistogramBinarizer(source)), BarcodeFormat.QR_CODE)
                ?: if (hasProduct) null else read(image, BarcodeFormat.QR_CODE) ?: readQrRegions(source)
            if (qr != null) add(DetectedCode(Barcode.FORMAT_QR_CODE, qr))
        }
        if (none { it.usable() }) {
            read(image, BarcodeFormat.DATA_MATRIX)?.let { add(DetectedCode(Barcode.FORMAT_DATA_MATRIX, it)) }
        }
        if (none { it.usable() }) addAll(scanSquareEnds(photo, primaryScanner))
        if (none { it.usable() }) {
            readObliqueQr(luminance, w, h)?.let { add(DetectedCode(Barcode.FORMAT_QR_CODE, it)) }
        }
    }
}

// On elongated pictures a small QR can disappear when the detector scales the full frame.
// Check both ends, keeping conflicting products for the choice dialog.
private fun scanSquareEnds(photo: Bitmap, primaryScanner: BarcodeScanner?): List<DetectedCode> {
    val side = minOf(photo.width, photo.height)
    if (side < 100 || maxOf(photo.width, photo.height) * 2 < 3 * side) return emptyList()
    val scanner = primaryScanner ?: BarcodeScanning.getClient()
    try {
        return buildList {
            for (end in 0..1) {
                val square = Bitmap.createBitmap(photo, end * (photo.width - side), end * (photo.height - side), side, side)
                try {
                    val codes = Tasks.await(scanner.process(InputImage.fromBitmap(square, 0)))
                    for (code in codes) {
                        val value = code.rawValue ?: continue
                        val candidate = DetectedCode(code.format, value)
                        if (candidate.usable() && candidate !in this) add(candidate)
                    }
                } catch (_: ExecutionException) {
                    // A failed region must not discard a code found in the opposite one.
                } finally {
                    square.recycle()
                }
            }
        }
    } finally {
        if (primaryScanner == null) scanner.close()
    }
}

// getBlackRow uses one threshold across the row. The 2D matrix adapts to local shadows.
private fun readShadedEan(image: BinaryBitmap): String? {
    if (image.width < 95 || image.height < 40) return null
    val matrix = image.blackMatrix
    val reader = EAN13Reader()
    val seen = mutableSetOf<String>()
    var bits = BitArray(matrix.width)
    for (y in 0 until matrix.height step maxOf(8, matrix.height / 512)) {
        bits = matrix.getRow(y, bits)
        for (direction in 0..1) {
            if (direction == 1) bits.reverse()
            try {
                val value = reader.decodeRow(y, bits, null).text
                if (!seen.add(value)) return value
                break
            } catch (_: ReaderException) {
                // Try the opposite direction on the same row.
            }
        }
    }
    return null
}

private fun readQrRegions(source: PlanarYUVLuminanceSource): String? {
    if (minOf(source.width, source.height) < 100) return null
    val width = source.width * 3 / 5
    val height = source.height / 2
    val reader = com.google.zxing.qrcode.QRCodeReader()
    for (top in listOf(0, source.height - height)) {
        for (left in listOf(0, source.width - width)) {
            val region = source.crop(left, top, width, height)
            try {
                return reader.decode(BinaryBitmap(GlobalHistogramBinarizer(region)),
                    mapOf(DecodeHintType.TRY_HARDER to true)).text
            } catch (_: ReaderException) {
                // A region may contain no code or just a part of one.
            }
        }
    }
    return null
}

// A single scan line through glare or a damaged bar can yield a different valid checksum.
// Average three adjacent rows and require the same digits on two disjoint strips.
internal fun readStripedEan(bytes: ByteArray, width: Int, height: Int): String? {
    if (width < 95 || height < 6) return null
    val reader = EAN13Reader()
    fun decode(row: BitArray): String? {
        for (direction in 0..1) {
            if (direction == 1) row.reverse()
            try {
                return reader.decodeRow(0, row, null).text
            } catch (_: ReaderException) {
                // Try the other direction before changing the bars.
            }
        }
        return null
    }
    val seen = mutableSetOf<String>()
    val widened = mutableSetOf<String>()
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
            val code = decode(bits)
            if (code != null) {
                if (!seen.add(code)) return code
                continue
            }
            // Thin ink can lose one pixel per black run. Keep these votes separate
            // and never widen a downsampled row or count a strip twice.
            if (scale != 1 || width < 2 * 95) continue
            for (x in width - 1 downTo 1) if (bits[x - 1]) bits.set(x)
            val retry = decode(bits) ?: continue
            if (!widened.add(retry)) return retry
        }
    }
    return null
}
