package com.niamniam.kbjy

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.os.Bundle
import android.os.SystemClock
import androidx.core.graphics.scale
import androidx.test.platform.app.InstrumentationRegistry
import com.googlecode.tesseract.android.TessBaseAPI
import com.niamniam.kbjy.scanner.LabelParser
import com.niamniam.kbjy.scanner.LabelGridImage
import com.niamniam.kbjy.scanner.decodePhoto
import com.niamniam.kbjy.scanner.evenLabelLighting
import org.json.JSONObject
import org.junit.Test
import java.io.File
import kotlin.math.roundToInt

/** Diagnostic only. Runs against the local working set, without bundling or downloading any photos. */
class LabelPassComparisonTest {
    private enum class Pass { ORIGINAL, AUTO, SMALL, CONTRAST, BINARY, SMOOTH, SHARP, INVERSE, SPARSE,
        RED, GREEN, BLUE, LIGHT_INK, WIDE, RED_LIGHTING, W125, W140, W160, W175, W200, GRID,
        TILT_LEFT, TILT_RIGHT, PERSPECTIVE_LEFT, PERSPECTIVE_RIGHT }

    @Test @DemoDataCommand
    fun compareSingleLanguagePasses() {
        val instrument = InstrumentationRegistry.getInstrumentation()
        val context = instrument.targetContext
        check(context.packageName == "com.niamniam.kbjy.regression073")
        val arguments = InstrumentationRegistry.getArguments()
        val photos = requireNotNull(arguments.getString("photos")).split(",")
        val language = arguments.getString("language") ?: "rus"
        require(language in listOf("rus", "eng"))
        val passes = arguments.getString("passes")?.split(",")?.map { Pass.valueOf(it) } ?: Pass.entries
        val root = File(context.filesDir, "tesseract")
        val api = TessBaseAPI()
        try {
            check(api.init(root.absolutePath, language))
            for (name in photos) {
                require(name.matches(Regex("[0-9]+-[0-9]+[.]jpg")))
                val photo = checkNotNull(decodePhoto(File(context.cacheDir, "packaging073/$name")))
                val edge = (arguments.getString("edge")?.toInt() ?: 1200).coerceIn(320, 2200)
                val ratio = minOf(1.0, edge.toDouble() / maxOf(photo.width, photo.height))
                val source = photo.scale(maxOf(1, (photo.width * ratio).roundToInt()), maxOf(1, (photo.height * ratio).roundToInt()))
                if (photo !== source) photo.recycle()
                try {
                    for (pass in passes) {
                        val start = SystemClock.elapsedRealtime()
                        if (pass == Pass.GRID) {
                            val grid = LabelGridImage.detect(source) as? LabelGridImage ?: continue
                            for (percent in listOf(100, 75, 60, 50, 42, 33)) {
                                val text = grid.read(percent) { bitmap, block ->
                                    api.setPageSegMode(if (block) TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK else TessBaseAPI.PageSegMode.PSM_SINGLE_LINE)
                                    api.setImage(bitmap)
                                    try { api.getUTF8Text().orEmpty() } finally { api.clear() }
                                }
                                val data = JSONObject().put("file", name).put("scale", percent).put("raw", text)
                                instrument.sendStatus(0, Bundle().apply { putString("measurement", data.toString()) })
                            }
                            continue
                        }
                        val input = variant(source, pass)
                        val raw = try {
                            api.setPageSegMode(when (pass) {
                                Pass.AUTO -> TessBaseAPI.PageSegMode.PSM_AUTO
                                Pass.SPARSE -> TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT
                                else -> TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK
                            })
                            api.setImage(input)
                            api.getUTF8Text().orEmpty()
                        } finally {
                            api.clear()
                            if (input !== source) input.recycle()
                        }
                        val label = LabelParser.parse(raw)
                        val row = JSONObject().put("file", name).put("pass", pass.name)
                            .put("ms", SystemClock.elapsedRealtime() - start)
                            .put("basis", label.basis?.name).put("kcal", label.calories)
                            .put("protein", label.protein).put("fat", label.fat).put("carbs", label.carbs)
                            .put("raw", raw.take(3500))
                        instrument.sendStatus(0, Bundle().apply { putString("measurement", row.toString()) })
                    }
                } finally { source.recycle() }
            }
        } finally { api.recycle() }
    }

    private fun variant(source: Bitmap, pass: Pass): Bitmap {
        val w = source.width
        val h = source.height
        when (pass) {
            Pass.ORIGINAL, Pass.AUTO, Pass.SPARSE -> return source
            Pass.TILT_LEFT, Pass.TILT_RIGHT, Pass.PERSPECTIVE_LEFT, Pass.PERSPECTIVE_RIGHT ->
                return adjustGeometry(source, pass)
            Pass.SMALL -> return source.scale(maxOf(1, w / 2), maxOf(1, h / 2))
            Pass.CONTRAST -> return evenLabelLighting(source)
            Pass.RED_LIGHTING -> return evenLabelLighting(source, redChannelOnly = true)
            Pass.WIDE -> return source.scale(w * 3 / 2, h)
            Pass.W125, Pass.W140, Pass.W160, Pass.W175, Pass.W200 ->
                return source.scale(w * pass.name.drop(1).toInt() / 100, h)
            else -> Unit
        }
        val adjusted = if (pass == Pass.BINARY) evenLabelLighting(source) else source
        val src = IntArray(w * h)
        adjusted.getPixels(src, 0, w, 0, 0, w, h)
        if (adjusted !== source) adjusted.recycle()
        for (i in src.indices) {
            val p = src[i]
            src[i] = when (pass) {
                Pass.RED -> Color.red(p)
                Pass.GREEN -> Color.green(p)
                Pass.BLUE -> Color.blue(p)
                else -> (Color.red(p) + 2 * Color.green(p) + Color.blue(p)) / 4
            }
        }
        val result = IntArray(w * h)
        for (i in src.indices) {
            val v = src[i]
            val tone = when {
                pass == Pass.BINARY -> if (v < 157) 0 else 255
                pass == Pass.INVERSE -> 255 - v
                pass == Pass.LIGHT_INK -> (310 - 4 * v).coerceIn(0, 255)
                pass == Pass.RED || pass == Pass.GREEN || pass == Pass.BLUE -> v
                i < w || i >= src.size - w || i % w == 0 || i % w == w - 1 -> v
                else -> {
                    val avg = (src[i - 1] + src[i + 1] + src[i - w] + src[i + w]) / 4
                    if (pass == Pass.SMOOTH) (avg + v) / 2 else (2 * v - avg).coerceIn(0, 255)
                }
            }
            result[i] = Color.rgb(tone, tone, tone)
        }
        return Bitmap.createBitmap(result, w, h, Bitmap.Config.ARGB_8888)
    }

    // Controlled variants only. Do not select a transform using the expected nutrient values.
    private fun adjustGeometry(source: Bitmap, pass: Pass): Bitmap {
        val w = source.width.toFloat()
        val h = source.height.toFloat()
        val matrix = Matrix()
        if (pass == Pass.TILT_LEFT || pass == Pass.TILT_RIGHT) {
            matrix.setRotate(if (pass == Pass.TILT_LEFT) -2f else 2f, w / 2, h / 2)
            val bounds = android.graphics.RectF(0f, 0f, w, h)
            matrix.mapRect(bounds)
            val scale = minOf(w / bounds.width(), h / bounds.height())
            matrix.postScale(scale, scale, w / 2, h / 2)
        } else {
            val left = if (pass == Pass.PERSPECTIVE_LEFT) .05f * h else 0f
            val right = if (pass == Pass.PERSPECTIVE_RIGHT) .05f * h else 0f
            check(matrix.setPolyToPoly(
                floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h), 0,
                floatArrayOf(0f, left, w, right, w, h - right, 0f, h - left), 0, 4,
            ))
        }
        val result = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        result.eraseColor(Color.WHITE)
        Canvas(result).drawBitmap(source, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
        return result
    }
}
