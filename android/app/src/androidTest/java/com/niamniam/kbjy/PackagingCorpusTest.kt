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
        check(context.packageName == "com.niamniam.kbjy.v072qa")
        val mode = InstrumentationRegistry.getArguments().getString("corpus")
        require(mode == "codes" || mode == "labels")
        val dir = File(context.cacheDir, "packaging072")
        val photos = dir.listFiles().orEmpty().filter { it.name.matches(Regex("[0-9]+-[0-9]+[.]jpg")) }.sorted()
        check(photos.isNotEmpty())
        val scanner = BarcodeScanning.getClient()
        try {
            for (file in photos) {
                val row = JSONObject().put("file", file.name)
                try {
                    val bitmap = checkNotNull(decodePhoto(file))
                    try {
                        if (mode == "codes") {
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
                            val label = LabelRecognizer.recognize(context, bitmap)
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
