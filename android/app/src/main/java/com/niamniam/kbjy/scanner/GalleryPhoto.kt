package com.niamniam.kbjy.scanner

import java.io.File
import java.io.IOException
import java.io.InputStream

internal const val GALLERY_LIMIT_MIB = 64

internal enum class GalleryCopy { COPIED, TOO_LARGE, FAILED }

internal fun copyGalleryPhoto(
    target: File,
    maxBytes: Long = GALLERY_LIMIT_MIB * 1024L * 1024,
    open: () -> InputStream?,
): GalleryCopy {
    var complete = false
    try {
        target.parentFile?.mkdirs()
        if (target.exists() && !target.delete()) return GalleryCopy.FAILED
        val input = open() ?: return GalleryCopy.FAILED
        input.use {
            target.outputStream().use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = 0L
                while (true) {
                    if (Thread.currentThread().isInterrupted) return GalleryCopy.FAILED
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (count == 0) return GalleryCopy.FAILED
                    if (total > maxBytes) return GalleryCopy.TOO_LARGE
                    output.write(buffer, 0, count)
                }
                if (total == 0L) return GalleryCopy.FAILED
            }
        }
        complete = true
        return GalleryCopy.COPIED
    } catch (_: IOException) {
        return GalleryCopy.FAILED
    } catch (_: SecurityException) {
        return GalleryCopy.FAILED
    } catch (_: IllegalArgumentException) {
        return GalleryCopy.FAILED
    } finally {
        if (!complete) target.delete()
    }
}
