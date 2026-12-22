package com.niamniam.kbjy

import android.os.Bundle
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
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
        check(context.packageName in setOf("com.niamniam.kbjy.v072qa", "com.niamniam.kbjy.regression073"))
        val mode = InstrumentationRegistry.getArguments().getString("corpus")
        require(mode == "codes" || mode == "labels" || mode == "quality")
        val dir = File(context.cacheDir, if (context.packageName.endsWith(".regression073")) "packaging073" else "packaging072")
        val selected = InstrumentationRegistry.getArguments().getString("photos")?.split(",")?.toSet()
        // file.jpg:left:top:right:bottom in normalized, EXIF-oriented coordinates.
        // A separate run preserves the full-frame baseline and cold-start timing.
        val crops = InstrumentationRegistry.getArguments().getString("cropBoxes")?.let { specification ->
            require(mode == "labels" && context.packageName.endsWith(".regression073"))
            val entries = specification.split(",")
            entries.associate { item ->
                val parts = item.split(":")
                require(parts.size == 5)
                parts[0] to CropBox(parts[1].toDouble(), parts[2].toDouble(), parts[3].toDouble(), parts[4].toDouble())
            }.also { require(it.size == entries.size && it.keys == selected) }
        }
        val photos = dir.listFiles().orEmpty().filter {
            it.name.matches(Regex("[0-9]+-[0-9]+[.]jpg")) && (selected == null || it.name in selected)
        }.sorted()
        check(photos.isNotEmpty() && (selected == null || photos.size == selected.size))
        val scanner = BarcodeScanning.getClient()
        try {
            for (file in photos) {
                val row = JSONObject().put("file", file.name)
                try {
                    val crop = crops?.getValue(file.name)
                    if (crop != null) row.put("crop", JSONArray(listOf(crop.left, crop.top, crop.right, crop.bottom)))
                    val bitmap = checkNotNull(decodePhoto(file, crop ?: CropBox.Full, preview = mode == "quality"))
                    try {
                        if (mode == "quality") {
                            row.put("warning", bitmap.photoWarning()?.name ?: "NONE")
                        } else if (mode == "codes") {
                            val codes = Tasks.await(scanner.process(InputImage.fromBitmap(bitmap, 0)), 30, TimeUnit.SECONDS)
                            val primary = codes.mapNotNull { code -> code.rawValue?.let { DetectedCode(code.format, it) } }
                            val start = android.os.SystemClock.elapsedRealtime()
                            val detected = completeCodes(bitmap, primary)
                            row.put("retryMs", android.os.SystemClock.elapsedRealtime() - start)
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
                            val label = LabelRecognizer.recognize(context, bitmap)
                            row.put("ocrMs", android.os.SystemClock.elapsedRealtime() - start)
                            if (InstrumentationRegistry.getArguments().getString("diagnose") == "true") {
                                val api = com.googlecode.tesseract.android.TessBaseAPI()
                                try {
                                    check(api.init(File(context.filesDir, "tesseract").absolutePath, "eng+rus"))
                                    api.setImage(bitmap)
                                    row.put("raw", api.getUTF8Text())
                                } finally { api.recycle() }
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
                    row.put("error", e.javaClass.simpleName)
                }
                instrumentation.sendStatus(0, Bundle().apply { putString("measurement", row.toString()) })
            }
        } finally {
            scanner.close()
        }
    }
}
