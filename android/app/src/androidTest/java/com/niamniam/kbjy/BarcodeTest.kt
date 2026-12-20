package com.niamniam.kbjy

import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.niamniam.kbjy.scanner.*
import java.io.File
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import org.junit.Assert.assertEquals
import org.junit.Test

class BarcodeTest {
    @Test
    fun bundledScannerReadsQrAndEan() {
        val scanner = BarcodeScanning.getClient()
        try {
            for ((format, value) in listOf(
                BarcodeFormat.QR_CODE to "NIAMNIAM-TEST",
                BarcodeFormat.EAN_13 to "4006381333931",
                BarcodeFormat.EAN_8 to "96385074",
                BarcodeFormat.DATA_MATRIX to "010460123456789321ABC",
            )) {
                val matrix = MultiFormatWriter().encode(value, format, 800, 800)
                val pixels = IntArray(matrix.width * matrix.height) { index ->
                    if (matrix[index % matrix.width, index / matrix.width]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
                }
                val bitmap = Bitmap.createBitmap(1000, 1000, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(android.graphics.Color.WHITE)
                bitmap.setPixels(pixels, 0, matrix.width, (1000 - matrix.width) / 2, (1000 - matrix.height) / 2,
                    matrix.width, matrix.height)
                try {
                    val result = Tasks.await(scanner.process(InputImage.fromBitmap(bitmap, 0)))
                    fun decoded(photo: Bitmap, codes: List<com.google.mlkit.vision.barcode.common.Barcode>): DetectedCode {
                        val primary = codes.mapNotNull { code -> code.rawValue?.let { DetectedCode(code.format, it) } }
                        val values = completeCodes(photo, primary)
                        assertEquals("Decoded $format", listOf(value), values.map { it.value })
                        return values.single()
                    }
                    val detection = decoded(bitmap, result)
                    assertEquals(listOf(detection), completeCodes(bitmap, listOf(detection)))
                    if (format != BarcodeFormat.EAN_8) {
                        assertEquals(listOf(detection), completeCodes(bitmap, emptyList()))
                    }
                    val sampled = simulateLargePhoto(bitmap)
                    try {
                        assertEquals(1280, sampled.width)
                        val scan = Tasks.await(scanner.process(InputImage.fromBitmap(sampled, 0)))
                        assertEquals(detection, decoded(sampled, scan))
                    } finally {
                        sampled.recycle()
                    }
                } finally {
                    bitmap.recycle()
                }
            }
        } finally {
            scanner.close()
        }
    }

    @Test fun brokenThinBarsNeedConsistentReadsAcrossSeparateStrips() {
        val value = "4006381333931"
        val matrix = MultiFormatWriter().encode(value, BarcodeFormat.EAN_13, 420, 90)
        val photo = Bitmap.createBitmap(620, 480, Bitmap.Config.ARGB_8888)
        try {
            photo.eraseColor(android.graphics.Color.WHITE)
            val noisy = IntArray(matrix.width * matrix.height) { i ->
                val x = i % matrix.width
                val y = i / matrix.width
                if (matrix[x, y] && (x + y) % 3 != 0) android.graphics.Color.BLACK else android.graphics.Color.WHITE
            }
            photo.setPixels(noisy, 0, matrix.width, 40, 350, matrix.width, matrix.height)
            val promo = DetectedCode(com.google.mlkit.vision.barcode.common.Barcode.FORMAT_QR_CODE, "promo")
            val codes = completeCodes(photo, listOf(promo))
            assertEquals(value, (selectCode(codes) as CodeSelection.Selected).code.value)
            assertEquals(promo, codes.first())
            photo.eraseColor(android.graphics.Color.WHITE)
            photo.setPixels(noisy, 0, matrix.width, 40, 351, matrix.width, 3)
            assertEquals(listOf(promo), completeCodes(photo, listOf(promo)))
        } finally { photo.recycle() }
    }

    @Test fun noFalsePositiveOnUnmarkedFrames() {
        val scanner = BarcodeScanning.getClient()
        val frame = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
        try {
            for (shade in listOf(android.graphics.Color.WHITE, android.graphics.Color.DKGRAY)) {
                frame.eraseColor(shade)
                val primary = Tasks.await(scanner.process(InputImage.fromBitmap(frame, 0))).mapNotNull { item ->
                    item.rawValue?.let { DetectedCode(item.format, it) }
                }
                assertEquals(CodeSelection.Empty, selectCode(completeCodes(frame, primary)))
            }
        } finally {
            scanner.close()
            frame.recycle()
        }
    }

    private fun simulateLargePhoto(bitmap: Bitmap): Bitmap {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val file = File.createTempFile("barcode", ".jpg", context.cacheDir)
        try {
            val photo = Bitmap.createScaledBitmap(bitmap, 2560, 2560, false)
            try {
                file.outputStream().use { check(photo.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            } finally {
                photo.recycle()
            }
            return requireNotNull(decodePhoto(file))
        } finally {
            file.delete()
        }
    }
}
