package com.niamniam.kbjy

import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.SystemClock
import androidx.core.graphics.scale
import androidx.test.platform.app.InstrumentationRegistry
import com.niamniam.kbjy.scanner.LabelBasis
import com.niamniam.kbjy.scanner.LabelRecognizer
import com.niamniam.kbjy.scanner.ParsedLabel
import org.json.JSONObject
import org.junit.Test
import java.io.File
import kotlin.math.roundToInt

/** Opt-in benchmark. Only bundled fixtures are read, never photos from the diary. */
class SmallLabelTimingTest {
    @Test @DemoDataCommand
    fun measureSmallLabels() {
        val instrument = InstrumentationRegistry.getInstrumentation()
        val context = instrument.targetContext
        val food = ParsedLabel(LabelBasis.PER_100_GRAMS, 120.0, 5.0, 3.0, 20.0)
        val fixtures = mapOf(
            "ru" to food, "en" to food,
            "drink-ru" to ParsedLabel(LabelBasis.PER_100_MILLILITERS, 45.0, 0.5, 0.1, 10.2),
            "two-columns" to ParsedLabel(LabelBasis.PER_100_GRAMS, 200.0, 10.0, 8.0, 22.0),
        )
        val cases = fixtures.keys.flatMap { name -> listOf(480, 720, 960).map { name to it } }
        val errors = mutableListOf<String>()
        // Warm up both model files before comparing forward and reverse runs.
        fun load(name: String) = instrument.context.assets.open("ocr/nutrition-$name.png").use {
            checkNotNull(BitmapFactory.decodeStream(it))
        }
        val warm = load("ru")
        try {
            check(LabelRecognizer.recognize(context, warm) == food)
        } finally {
            warm.recycle()
        }
        for ((run, order) in listOf(cases, cases.reversed()).withIndex()) {
            for ((name, width) in order) {
                val source = load(name)
                val image = try {
                    source.scale(width, (width.toDouble() * source.height / source.width).roundToInt())
                } finally {
                    source.recycle()
                }
                try {
                    var primary = 0L
                    val start = SystemClock.elapsedRealtimeNanos()
                    val result = LabelRecognizer.recognize(context, image) {
                        check(primary == 0L)
                        primary = SystemClock.elapsedRealtimeNanos()
                    }
                    val end = SystemClock.elapsedRealtimeNanos()
                    check(primary in start..end)
                    val expected = fixtures.getValue(name)
                    fun ParsedLabel.values() = listOf(calories, protein, fat, carbs)
                    val wrong = result.values().zip(expected.values()).count { (actual, target) ->
                        actual != null && actual != target
                    }
                    if (wrong > 0 || (result.basis != null && result.basis != expected.basis) ||
                        (result.basis == null && result.values().any { it != null })) {
                        errors += "$name/$width $result"
                    }
                    val peak = File("/proc/self/status").useLines { lines ->
                        lines.first { it.startsWith("VmHWM:") }.substringAfter(':').trim().substringBefore(' ').toLong()
                    }
                    val data = JSONObject().put("name", name).put("width", width).put("run", run)
                        .put("primaryUs", (primary - start) / 1000).put("afterUs", (end - primary) / 1000)
                        .put("totalUs", (end - start) / 1000).put("peakKiB", peak)
                        .put("filled", result.values().count { it != null }).put("wrong", wrong)
                        .put("result", result.toString())
                    instrument.sendStatus(0, Bundle().apply { putString("smallLabel", data.toString()) })
                } finally {
                    image.recycle()
                }
            }
        }
        check(errors.isEmpty()) { errors.joinToString() }
    }
}
