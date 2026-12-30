package com.niamniam.kbjy.scanner

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ObliqueQrTest {
    @Test fun readsBothSlopesAndLargePhotosWithoutChangingTheInput() {
        val message = "Side panel 075"
        val qr = QRCodeWriter().encode(message, BarcodeFormat.QR_CODE, 174, 174)
        for (slope in listOf(-1, 1)) for (scale in listOf(1, 2)) {
            val width = 803 * scale
            val height = 907 * scale
            val photo = ByteArray(width * height) { -1 }
            for (y in 0 until height) for (x in 0 until width) {
                val u = x / scale - 300
                val v = y / scale - 190 - slope * u
                if (u in 0 until qr.width && v in 0 until 3 * qr.height && qr[u, v / 3]) {
                    photo[y * width + x] = 0
                }
            }
            val original = photo.copyOf()
            assertEquals(message, readObliqueQr(photo, width, height))
            org.junit.Assert.assertArrayEquals(original, photo)
        }
    }

    @Test fun ignoresSmallAndUnmarkedFrames() {
        assertNull(readObliqueQr(ByteArray(99 * 200), 99, 200))
        assertNull(readObliqueQr(ByteArray(600 * 501) { -1 }, 600, 501))
    }
}
