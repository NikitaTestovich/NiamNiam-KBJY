package com.niamniam.kbjy.scanner

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader

// A narrow side panel can compress the horizontal axis and tilt the rows.
// Undo both together by sampling one row in three, with a column-dependent offset.
internal fun readObliqueQr(gray: ByteArray, width: Int, height: Int): String? {
    if (minOf(width, height) < 100) return null
    val step = (maxOf(width, height) + 1535) / 1536
    val w = width / step
    val h = height / step
    val rows = (h + w) / 3
    val pixels = ByteArray(w * rows) // At most 1536 × 1024, reused for both slopes.
    for (forward in listOf(true, false)) {
        pixels.fill(0xff.toByte())
        for (x in 0 until w) {
            val offset = (if (forward) w - x else x) / 3
            var source = x * step
            var target = offset * w + x
            repeat(h / 3) {
                pixels[target] = gray[source]
                source += 3 * step * width
                target += w
            }
        }
        val source = PlanarYUVLuminanceSource(pixels, w, rows, 0, 0, w, rows, false)
        try {
            return QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)),
                mapOf(DecodeHintType.TRY_HARDER to true)).text
        } catch (_: ReaderException) {
            // Only a fully decoded QR is a candidate.
        }
    }
    return null
}
