package com.niamniam.kbjy

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import com.niamniam.kbjy.scanner.CropBox
import com.niamniam.kbjy.scanner.GalleryCopy
import com.niamniam.kbjy.scanner.copyGalleryPhoto
import com.niamniam.kbjy.scanner.decodePhoto
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class CropPhotoTest {
    private fun withJpeg(width: Int, height: Int, verify: (File) -> Unit) {
        val file = File.createTempFile("crop-test", ".jpg", ApplicationProvider.getApplicationContext<Context>().cacheDir)
        try {
            val source = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val paint = Paint()
            val canvas = Canvas(source)
            listOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW).forEachIndexed { index, color ->
                val x = (index % 2) * width / 2f
                val y = (index / 2) * height / 2f
                paint.color = color
                canvas.drawRect(x, y, x + width / 2f, y + height / 2f, paint)
            }
            file.outputStream().use { assertTrue(source.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
            source.recycle()
            verify(file)
        } finally {
            file.delete()
        }
    }

    @Test fun orientedTopLeftMatchesPreviewForAllExifAndManualTurns() = withJpeg(256, 128) { file ->
        val corner = CropBox(0.0, 0.0, .5, .5)
        for (orientation in 1..8) {
            ExifInterface(file.absolutePath).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
                saveAttributes()
            }
            val preview = checkNotNull(decodePhoto(file))
            for (turns in 0..3) {
                val region = checkNotNull(decodePhoto(file, corner, turns))
                val x = if (turns < 2) preview.width / 4 else 3 * preview.width / 4
                val y = if (turns == 0 || turns == 3) preview.height / 4 else 3 * preview.height / 4
                assertEquals("EXIF $orientation turns $turns", preview.getPixel(x, y),
                    region.getPixel(region.width / 2, region.height / 2))
                assertEquals((if (turns % 2 == 0) preview.width else preview.height) / 2, region.width)
                region.recycle()
            }
            preview.recycle()
        }
    }

    @Test fun largeGalleryCropAfterRotationMatchesTheOriginal() = withJpeg(4608, 1536) { source ->
        val bytes = source.readBytes()
        val copy = File.createTempFile("gallery-crop", ".jpg", source.parentFile)
        try {
            assertEquals(GalleryCopy.COPIED, copyGalleryPhoto(copy) { source.inputStream() })
            val preview = checkNotNull(decodePhoto(copy, turns = 1, preview = true))
            assertEquals(1152, preview.height)
            preview.recycle()
            val corner = CropBox(0.0, 0.0, 0.5, 0.5)
            val crop = checkNotNull(decodePhoto(copy, corner, turns = 1))
            assertEquals(768, crop.width)
            assertEquals(2304, crop.height)
            assertTrue(Color.blue(crop.getPixel(384, 1152)) > 240)
            crop.recycle()
        } finally {
            copy.delete()
        }
        assertArrayEquals(bytes, source.readBytes())
    }

    @Test fun smallRegionOfLargeJpegKeepsOriginalDetailWithinBudget() = withJpeg(4608, 1536) { file ->
        val full = checkNotNull(decodePhoto(file))
        assertEquals(2304, full.width)
        full.recycle()
        val region = checkNotNull(decodePhoto(file, CropBox(.25, .0, .75, 1.0), 0))
        assertEquals(2304, region.width)
        assertEquals(1536, region.height)
        assertTrue(region.byteCount <= 24 * 1024 * 1024)
        region.recycle()
        assertNull(decodePhoto(file, CropBox(0.0, 0.0, .001, 1.0), 0))
    }
}
