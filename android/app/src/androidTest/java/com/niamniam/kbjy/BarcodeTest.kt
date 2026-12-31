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
import org.junit.Assert.assertTrue
import org.junit.Test

class BarcodeTest {
    @Test fun smallQrIsReadEvenWhenTheProductWasAlreadyRecognized() {
        val ean = DetectedCode(com.google.mlkit.vision.barcode.common.Barcode.FORMAT_EAN_13, "4006381333931")
        val qr = DetectedCode(com.google.mlkit.vision.barcode.common.Barcode.FORMAT_QR_CODE, "https://example.org/promo")
        val frame = Bitmap.createBitmap(1050, 1150, Bitmap.Config.ARGB_8888)
        try {
            frame.eraseColor(android.graphics.Color.WHITE)
            for ((format, value, width, height, y) in listOf(
                CodePatch(BarcodeFormat.EAN_13, ean.value, 315, 80, 650),
                CodePatch(BarcodeFormat.QR_CODE, qr.value, 100, 100, 740),
            )) {
                val bits = MultiFormatWriter().encode(value, format, width, height)
                val pixels = IntArray(width * height) { i ->
                    if (bits[i % width, i / width]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
                }
                frame.setPixels(pixels, 0, width, 35, y, width, height)
            }
            val both = completeCodes(frame, listOf(ean))
            assertEquals(listOf(ean, qr), both)
            assertEquals(CodeSelection.Selected(ean), selectCode(both))
            assertEquals(both, completeCodes(frame, both))
            assertEquals(CodeSelection.Selected(ean), selectCode(completeCodes(frame, listOf(qr))))
        } finally { frame.recycle() }
    }

    private data class CodePatch(val format: BarcodeFormat, val value: String, val width: Int, val height: Int, val y: Int)

    @Test
    fun bundledScannerReadsQrAndEan() {
        val scanner = BarcodeScanning.getClient()
        try {
            for ((format, value) in listOf(
                BarcodeFormat.QR_CODE to "NIAMNIAM-TEST",
                BarcodeFormat.EAN_13 to "4006381333931",
                BarcodeFormat.EAN_8 to "96385074",
                BarcodeFormat.DATA_MATRIX to "010460123456789321ABC",
                BarcodeFormat.QR_CODE to "https://id.gs1.org/01/04601234567893/21/ABC",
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
                    if (format == BarcodeFormat.DATA_MATRIX || value.startsWith("https://id.gs1.org/")) {
                        val selected = selectCode(listOf(detection)) as CodeSelection.Selected
                        assertEquals("4601234567893", selected.code.value)
                        assertTrue(selected.code.product)
                    }
                    assertEquals(listOf(detection), completeCodes(bitmap, listOf(detection)))
                    assertEquals(listOf(detection), completeCodes(bitmap, emptyList()))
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

    @Test fun localContrastRecoversShadedEanNextToBrightAndDarkAreas() {
        val value = "4006381333931"
        val matrix = MultiFormatWriter().encode(value, BarcodeFormat.EAN_13, 230, 80)
        val bitmap = Bitmap.createBitmap(1100, 620, Bitmap.Config.ARGB_8888)
        try {
            val pixels = IntArray(bitmap.width * bitmap.height) { i ->
                val x = i % bitmap.width
                val y = i / bitmap.width
                val shade = when {
                    x < 280 -> 0
                    x >= 800 -> 255
                    x in 380 until 610 && y in 440 until 520 && matrix[x - 380, y - 440] -> 45
                    else -> 94
                }
                android.graphics.Color.rgb(shade, shade, shade)
            }
            bitmap.setPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            val result = selectCode(completeCodes(bitmap, emptyList()))
            assertEquals(value, (result as? CodeSelection.Selected)?.code?.value)
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height,
                android.graphics.Matrix().apply { setRotate(90f) }, false)
            try {
                assertEquals(result, selectCode(completeCodes(rotated, emptyList())))
            } finally { rotated.recycle() }
        } finally { bitmap.recycle() }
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

    @Test fun tiltedEanWithGlareAndCurvedBars() {
        val value = "4006381333931"
        val bars = MultiFormatWriter().encode(value, BarcodeFormat.EAN_13, 420, 1)
        val frame = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
        try {
            for (slope in listOf(-0.5, 0.25)) {
                frame.eraseColor(android.graphics.Color.WHITE)
                val pixels = IntArray(640 * 480) { index ->
                    val x = index % 640 - 320
                    val y = index / 640 - 240 - (slope * x).toInt() - x * x / 3600
                    if (x in -210..209 && y in -26..26 && y !in 0..4 && bars[x + 210, 0])
                        android.graphics.Color.BLACK else android.graphics.Color.WHITE
                }
                frame.setPixels(pixels, 0, 640, 0, 0, 640, 480)
                val selected = selectCode(completeCodes(frame, emptyList())) as CodeSelection.Selected
                assertEquals(value, selected.code.value)
            }
        } finally { frame.recycle() }
    }

    @Test fun checkingBothEndsLeavesTheOriginalScannerReadyForAnotherPhoto() {
        val scanner = BarcodeScanning.getClient()
        val frame = Bitmap.createBitmap(900, 300, Bitmap.Config.ARGB_8888)
        try {
            frame.eraseColor(android.graphics.Color.WHITE)
            fun scan() = Tasks.await(scanner.process(InputImage.fromBitmap(frame, 0)))
            assertTrue(scan().isEmpty())
            assertTrue(completeCodes(frame, emptyList(), scanner).isEmpty())
            val qr = MultiFormatWriter().encode("NEXT-PHOTO", BarcodeFormat.QR_CODE, 240, 240)
            val pixels = IntArray(240 * 240) { if (qr[it % 240, it / 240]) -16777216 else -1 }
            frame.setPixels(pixels, 0, 240, 330, 30, 240, 240)
            assertEquals("NEXT-PHOTO", scan().single().rawValue)
        } finally {
            scanner.close()
            frame.recycle()
        }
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
