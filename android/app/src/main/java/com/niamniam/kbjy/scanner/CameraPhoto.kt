package com.niamniam.kbjy.scanner

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Matrix
import android.graphics.Rect
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.IOException

internal fun Bitmap.photoWarning(): PhotoWarning? = labelQuality(width, height) { y, row ->
    getPixels(row, 0, width, 0, y, width, 1)
}

internal fun decodePhoto(file: File, crop: CropBox = CropBox.Full, turns: Int = 0, preview: Boolean = false): Bitmap? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, options)
    val orientation = runCatching {
        ExifInterface(file.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    val area = if (crop == CropBox.Full) {
        PixelCrop(0, 0, options.outWidth, options.outHeight)
    } else {
        crop.originalPixels(options.outWidth, options.outHeight, orientation, turns) ?: return null
    }
    options.inSampleSize = photoSampleSize(area.right - area.left, area.bottom - area.top) ?: return null
    if (preview) {
        val longest = maxOf(area.right - area.left, area.bottom - area.top)
        while (longest > 1280 * options.inSampleSize) options.inSampleSize *= 2
    }
    options.inJustDecodeBounds = false
    options.inPreferredConfig = Bitmap.Config.ARGB_8888
    val original = if (crop == CropBox.Full) {
        BitmapFactory.decodeFile(file.absolutePath, options)
    } else {
        decodeRegion(file, area, options)
    } ?: return null
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.postRotate(90f); matrix.postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.postRotate(270f); matrix.postScale(-1f, 1f) }
    }
    matrix.postRotate(turns.mod(4) * 90f)
    if (matrix.isIdentity) return original
    val rotated = Bitmap.createBitmap(original, 0, 0, original.width, original.height, matrix, true)
    if (rotated !== original) original.recycle()
    return rotated
}

private fun decodeRegion(file: File, area: PixelCrop, options: BitmapFactory.Options): Bitmap? {
    return try {
        val decoder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            BitmapRegionDecoder.newInstance(file.absolutePath)
        } else {
            @Suppress("DEPRECATION")
            BitmapRegionDecoder.newInstance(file.absolutePath, false) ?: return null
        }
        try {
            decoder.decodeRegion(Rect(area.left, area.top, area.right, area.bottom), options)
        } finally {
            decoder.recycle()
        }
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}
