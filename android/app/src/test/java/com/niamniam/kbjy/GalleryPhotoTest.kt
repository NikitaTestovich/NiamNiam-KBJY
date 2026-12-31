package com.niamniam.kbjy

import com.niamniam.kbjy.scanner.GalleryCopy
import com.niamniam.kbjy.scanner.copyGalleryPhoto
import java.io.File
import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class GalleryPhotoTest {
    @Test fun interruptedCopyStopsBeforeReadingAnotherBlock() {
        val target = File.createTempFile("interrupted-gallery", ".jpg")
        val source = object : java.io.ByteArrayInputStream(ByteArray(32)) {
            override fun read(dst: ByteArray, offset: Int, length: Int): Int {
                Thread.currentThread().interrupt()
                return super.read(dst, offset, 1)
            }
        }
        try {
            val result = java.util.concurrent.FutureTask { copyGalleryPhoto(target) { source } }
            Thread(result).start()
            assertEquals(GalleryCopy.FAILED, result.get(5, java.util.concurrent.TimeUnit.SECONDS))
            assertEquals(31, source.available())
            assertFalse(target.exists())
        } finally { target.delete() }
    }

    @Test fun preservesOriginalAndRejectsPartialCopies() {
        val target = File.createTempFile("gallery", ".jpg")
        try {
            val source = byteArrayOf(1, 2, 3)
            assertEquals(GalleryCopy.COPIED, copyGalleryPhoto(target, 3) { source.inputStream() })
            assertArrayEquals(source, target.readBytes())
            assertEquals(GalleryCopy.TOO_LARGE, copyGalleryPhoto(target, 2) { source.inputStream() })
            assertFalse(target.exists())
            assertArrayEquals(byteArrayOf(1, 2, 3), source)
            assertEquals(GalleryCopy.FAILED, copyGalleryPhoto(target) { null })
            assertEquals(GalleryCopy.FAILED, copyGalleryPhoto(target) { byteArrayOf().inputStream() })
            assertEquals(GalleryCopy.FAILED, copyGalleryPhoto(target) { throw IOException() })
            assertEquals(GalleryCopy.FAILED, copyGalleryPhoto(target) { throw SecurityException() })
            assertFalse(target.exists())
        } finally {
            target.delete()
        }
    }
}
