package com.niamniam.kbjy

import android.os.Bundle
import android.os.SystemClock
import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.googlecode.tesseract.android.TessBaseAPI
import com.niamniam.kbjy.scanner.*
import java.io.File
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test

/** Opt-in local measurement. Photos and expected values stay outside the APK. */
class PackagingCorpusTest {
    @DemoDataCommand
    @Test fun readImages() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val trial = context.packageName == "com.niamniam.kbjy.gallerytest"
        check(trial || context.packageName in setOf("com.niamniam.kbjy.v072qa", "com.niamniam.kbjy.regression073"))
        val mode = InstrumentationRegistry.getArguments().getString("corpus")
        require(mode == "codes" || mode == "labels" || mode == "quality")
        val dir = File(context.cacheDir, if (trial) "packaging075" else if (context.packageName.endsWith(".regression073")) "packaging073" else "packaging072")
        val selected = InstrumentationRegistry.getArguments().getString("photos")?.split(",")?.toSet()
        // file.jpg:left:top:right:bottom in normalized, EXIF-oriented coordinates.
        // Optionally append four x:y pairs relative to this crop (TL, TR, BL, BR).
        // A separate run preserves the full-frame baseline and cold-start timing.
        val corners = mutableMapOf<String, TableQuad>()
        val crops = InstrumentationRegistry.getArguments().getString("cropBoxes")?.let { specification ->
            require(mode == "labels" && (trial || context.packageName.endsWith(".regression073")))
            val entries = specification.split(",")
            entries.associate { item ->
                val parts = item.split(":")
                require(parts.size == 5 || (trial && parts.size == 13))
                if (parts.size == 13) corners[parts[0]] = manualCorners(parts.drop(5))
                parts[0] to CropBox(parts[1].toDouble(), parts[2].toDouble(), parts[3].toDouble(), parts[4].toDouble())
            }.also { require(it.size == entries.size && it.keys == selected) }
        }
        val photos = dir.listFiles().orEmpty().filter {
            it.name.matches(Regex("[0-9]+-[0-9]+[.]jpg")) && (selected == null || it.name in selected)
        }.sorted()
        check(photos.isNotEmpty() && (selected == null || photos.size == selected.size))
        val order = InstrumentationRegistry.getArguments().getString("codeOrder")
        val sequence = when (order) {
            null -> photos
            "forward", "reverse" -> {
                require(trial && mode == "codes")
                val ordered = if (order == "reverse") photos.asReversed() else photos
                ordered + ordered.first()
            }
            else -> error("Unknown codeOrder")
        }
        val initStart = SystemClock.elapsedRealtime()
        val scanner = BarcodeScanning.getClient()
        val initMs = SystemClock.elapsedRealtime() - initStart
        val compareGallery = InstrumentationRegistry.getArguments().getString("compareGallery") == "true"
        val diagnose = InstrumentationRegistry.getArguments().getString("diagnose") == "true"
        fun diagnosticText(bitmap: Bitmap, sparse: Boolean = false): String? {
            val api = TessBaseAPI()
            try {
                check(api.init(File(context.filesDir, "tesseract").absolutePath, "eng+rus"))
                if (sparse) api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT)
                api.setImage(bitmap)
                return api.getUTF8Text()
            } finally { api.recycle() }
        }
        if (compareGallery || corners.isNotEmpty()) {
            require(trial && mode == "labels" && crops != null)
            require(corners.isEmpty() || (!compareGallery && corners.keys == selected))
            require(listOf("findTable", "perspective", "lighting", "tilt").none {
                InstrumentationRegistry.getArguments().containsKey(it)
            })
        }
        val mismatches = mutableListOf<String>()
        try {
            for ((index, file) in sequence.withIndex()) {
                val row = JSONObject().put("file", file.name)
                try {
                    val search = trial && mode == "labels" && InstrumentationRegistry.getArguments().getString("findTable") == "true"
                    val crop = if (search) {
                        val preview = checkNotNull(decodePhoto(file, preview = true))
                        val start = android.os.SystemClock.elapsedRealtime()
                        try {
                            val box = LabelRecognizer.findTable(context, preview)
                            row.put("searchMs", android.os.SystemClock.elapsedRealtime() - start)
                            if (diagnose && box == null) row.put("searchRaw", diagnosticText(preview, sparse = true))
                            box
                        } finally {
                            preview.recycle()
                        }
                    } else crops?.getValue(file.name)
                    if (search && crop == null) {
                        row.put("noSuggestion", true)
                        instrumentation.sendStatus(0, Bundle().apply { putString("measurement", row.toString()) })
                        continue
                    }
                    if (crop != null) row.put("crop", JSONArray(listOf(crop.left, crop.top, crop.right, crop.bottom)))
                    val decodeStart = SystemClock.elapsedRealtime()
                    val decoded = checkNotNull(decodePhoto(file, crop ?: CropBox.Full, preview = mode == "quality"))
                    val decodeMs = SystemClock.elapsedRealtime() - decodeStart
                    val perspective = InstrumentationRegistry.getArguments().getString("perspective")
                    val quad = corners[file.name]
                    val bitmap = if (quad != null) {
                        row.put("corners", JSONArray(quad.points.flatMap { listOf(it.x, it.y) }))
                        val before = SystemClock.elapsedRealtime()
                        try {
                            decoded.rectifyTable(quad)
                        } finally {
                            row.put("correctionMs", SystemClock.elapsedRealtime() - before)
                            decoded.recycle()
                        }
                    } else if (trial && mode == "labels" && perspective in listOf("angled", "corrected")) {
                        val angled = try { simulatePerspective(decoded) } finally { decoded.recycle() }
                        if (perspective == "angled") angled else {
                            val before = android.os.SystemClock.elapsedRealtime()
                            try {
                                angled.rectifyTable(TableQuad.Full.move(0, .1, 0.0).move(1, -.1, 0.0))
                            } finally {
                                row.put("correctionMs", android.os.SystemClock.elapsedRealtime() - before)
                                angled.recycle()
                            }
                        }
                    } else if (trial && mode == "labels" && InstrumentationRegistry.getArguments().getString("lighting") == "true") {
                        val before = android.os.SystemClock.elapsedRealtime()
                        decoded.evenLighting().also { row.put("lightingMs", android.os.SystemClock.elapsedRealtime() - before) }
                    } else if (trial && mode == "labels" && InstrumentationRegistry.getArguments().getString("tilt") == "true") {
                        val before = android.os.SystemClock.elapsedRealtime()
                        val angle = decoded.detectLabelTilt()
                        row.put("angle", angle)
                        decoded.straightenLabel(angle).also {
                            if (it !== decoded) decoded.recycle()
                            row.put("tiltMs", android.os.SystemClock.elapsedRealtime() - before)
                        }
                    } else decoded
                    try {
                        if (mode == "quality") {
                            row.put("warning", bitmap.photoWarning()?.name ?: "NONE")
                        } else if (mode == "codes") {
                            val primaryStart = SystemClock.elapsedRealtime()
                            val codes = Tasks.await(scanner.process(InputImage.fromBitmap(bitmap, 0)), 30, TimeUnit.SECONDS)
                            val primary = codes.mapNotNull { code -> code.rawValue?.let { DetectedCode(code.format, it) } }
                            val start = SystemClock.elapsedRealtime()
                            val detected = completeCodes(bitmap, primary, scanner)
                            val end = SystemClock.elapsedRealtime()
                            row.put("retryMs", end - start)
                            if (order != null) {
                                row.put("index", index).put("width", bitmap.width).put("height", bitmap.height)
                                    .put("decodeMs", decodeMs).put("primaryMs", start - primaryStart)
                                    .put("totalMs", end - decodeStart)
                                if (index == 0) row.put("initMs", initMs)
                            }
                            row.put("codes", JSONArray(detected.map {
                                JSONObject().put("format", it.format).put("value", it.value)
                            }))
                            when (val choice = selectCode(detected)) {
                                CodeSelection.Empty -> row.put("empty", true)
                                is CodeSelection.Selected -> row.put("selected", choice.code.value)
                                is CodeSelection.Choose -> row.put("options", JSONArray(choice.options.map { it.value }))
                            }
                        } else {
                            val start = android.os.SystemClock.elapsedRealtime()
                            var primaryEnd = start
                            val label = LabelRecognizer.recognize(context, bitmap) {
                                primaryEnd = SystemClock.elapsedRealtime()
                            }
                            val end = SystemClock.elapsedRealtime()
                            row.put("ocrMs", end - start)
                                .put("primaryMs", primaryEnd - start)
                                .put("afterPrimaryMs", end - primaryEnd)
                            if (compareGallery) {
                                val copy = File.createTempFile("gallery-check-", ".jpg", context.cacheDir)
                                try {
                                    check(copyGalleryPhoto(copy) { file.inputStream() } == GalleryCopy.COPIED)
                                    val imported = checkNotNull(decodePhoto(copy, checkNotNull(crop)))
                                    try {
                                        val samePixels = bitmap.sameAs(imported)
                                        val sameResult = label == LabelRecognizer.recognize(context, imported)
                                        row.put("samePixels", samePixels).put("sameResult", sameResult)
                                        check(samePixels && sameResult)
                                    } finally { imported.recycle() }
                                } finally { check(copy.delete() || !copy.exists()) }
                            }
                            if (diagnose) row.put("raw", diagnosticText(bitmap))
                            if (InstrumentationRegistry.getArguments().getString("blueProbe") == "true") {
                                row.put("energyReads", energyReads(bitmap, File(context.filesDir, "tesseract")))
                            }
                            row.put("issues", JSONArray(reviewLabel(label).map { "${it.field}:${it.reason}" }))
                            row.put("basis", label.basis?.name)
                                .put("kcal", label.calories).put("protein", label.protein)
                                .put("fat", label.fat).put("carbs", label.carbs)
                        }
                    } finally {
                        bitmap.recycle()
                    }
                } catch (e: Exception) {
                    if (compareGallery || order != null || corners.isNotEmpty()) mismatches += file.name
                    row.put("error", e.javaClass.simpleName)
                }
                instrumentation.sendStatus(0, Bundle().apply { putString("measurement", row.toString()) })
            }
        } finally {
            scanner.close()
        }
        check(mismatches.isEmpty()) { "Measurement failed for $mismatches" }
    }

    private fun energyReads(bitmap: Bitmap, models: File): JSONArray {
        val api = TessBaseAPI()
        val reads = JSONArray()
        try {
            check(api.init(models.absolutePath, "rus"))
            api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT)
            api.setImage(bitmap)
            api.getUTF8Text()
            val words = readTableLines(api, TessBaseAPI.PageIteratorLevel.RIL_WORD)
            val heading = words.singleOrNull { it.text.equals("энергетическая", true) } ?: return reads
            val subtitle = words.singleOrNull { it.text.contains("калорийность", true) } ?: return reads
            val h = heading.bottom - heading.top
            if (h <= 0 || kotlin.math.abs(subtitle.left - heading.left) > h ||
                subtitle.top !in heading.bottom - h / 2..heading.bottom + h) return reads
            val values = words.filter { it.left > heading.right && (it.top + it.bottom) / 2 in heading.top..heading.bottom }
            if (values.isEmpty()) return reads
            val x = maxOf(heading.right, values.minOf { it.left } - 3 * h / 2)
            val y = maxOf(0, heading.top - h / 4)
            val w = minOf(bitmap.width, values.maxOf { it.right } + h / 2) - x
            val height = minOf(bitmap.height, subtitle.bottom + h / 3) - y
            val pixels = IntArray(w * height)
            bitmap.getPixels(pixels, 0, w, x, y, w, height)
            for (i in pixels.indices) {
                val tone = 255 - android.graphics.Color.red(pixels[i])
                pixels[i] = android.graphics.Color.rgb(tone, tone, tone)
            }
            val red = Bitmap.createBitmap(pixels, w, height, Bitmap.Config.ARGB_8888)
            val adjusted = try { evenLabelLighting(red) } finally { red.recycle() }
            try {
                for (scale in listOf(2, 3)) {
                    val large = Bitmap.createScaledBitmap(adjusted, w * scale * 7 / 4, height * scale, true)
                    val padded = Bitmap.createBitmap(large.width + 48, large.height + 48, Bitmap.Config.ARGB_8888)
                    try {
                        padded.eraseColor(android.graphics.Color.WHITE)
                        android.graphics.Canvas(padded).drawBitmap(large, 24f, 24f, null)
                        api.clear()
                        api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK)
                        api.setImage(padded)
                        reads.put(api.getUTF8Text().orEmpty().trim())
                    } finally { padded.recycle(); large.recycle() }
                }
            } finally { adjusted.recycle() }
        } finally { api.recycle() }
        return reads
    }

    private fun manualCorners(values: List<String>): TableQuad {
        var quad = TableQuad.Full
        values.chunked(2).forEachIndexed { index, (sx, sy) ->
            val x = sx.toDouble()
            val y = sy.toDouble()
            require(x in 0.0..1.0 && y in 0.0..1.0)
            val start = quad.points[index]
            // Replay the editor handles and reject any move refused by the editor.
            quad = quad.move(index, x - start.x, y - start.y)
            val point = quad.points[index]
            require(kotlin.math.abs(point.x - x) < 1e-9 && kotlin.math.abs(point.y - y) < 1e-9)
        }
        require(quad != TableQuad.Full)
        return quad
    }
}

// Controlled distortion for paired OCR runs. The top edge is 80% of the bottom edge.
internal fun simulatePerspective(source: Bitmap): Bitmap {
    val w = source.width.toFloat()
    val h = source.height.toFloat()
    val transform = android.graphics.Matrix()
    check(transform.setPolyToPoly(floatArrayOf(0f, 0f, w, 0f, 0f, h, w, h), 0,
        floatArrayOf(.1f * w, 0f, .9f * w, 0f, 0f, h, w, h), 0, 4))
    val angled = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
    angled.eraseColor(android.graphics.Color.WHITE)
    android.graphics.Canvas(angled).drawBitmap(source, transform, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
    return angled
}
