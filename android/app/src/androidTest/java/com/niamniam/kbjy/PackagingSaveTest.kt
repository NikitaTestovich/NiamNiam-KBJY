package com.niamniam.kbjy

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.niamniam.kbjy.data.DiaryDatabase
import com.niamniam.kbjy.profile.*
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Opt-in replay of complete reference labels. Both photos and the manifest stay outside Git. */
class PackagingSaveTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val labels = listOf("Калории, ккал", "Белки, г", "Жиры, г", "Углеводы, г")

    private fun values() = labels.map { label ->
        val field = compose.onNodeWithText(label).fetchSemanticsNode()
        field.config[SemanticsProperties.EditableText].text.replace(',', '.').toDoubleOrNull()
    }

    private fun photoMonitor(photo: File) = object : Instrumentation.ActivityMonitor() {
        override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
            if (intent.action != MediaStore.ACTION_IMAGE_CAPTURE) return null
            @Suppress("DEPRECATION")
            val output = requireNotNull(intent.getParcelableExtra<Uri>(MediaStore.EXTRA_OUTPUT))
            requireNotNull(context.contentResolver.openOutputStream(output)).use { stream ->
                photo.inputStream().use { it.copyTo(stream) }
            }
            return Instrumentation.ActivityResult(Activity.RESULT_OK, null)
        }
    }

    @Test @DemoDataCommand
    fun correctAndSave() {
        check(context.packageName == "com.niamniam.kbjy.labelreview072")
        val dir = File(context.cacheDir, "packaging072")
        val cases = JSONArray(File(dir, "save.json").readText())
        require(cases.length() > 0)
        ProfileStore(context).save(Profile(Sex.MALE, 30, 175.0, 75.0, 1.2, AppLanguage.RUSSIAN, AppTheme.LIGHT), null)
        for (i in 0 until cases.length()) {
            val item = cases.getJSONObject(i)
            val file = item.getString("file")
            require(file.matches(Regex("[0-9]+-[0-9]+[.]jpg")))
            val monitor = photoMonitor(File(dir, file))
            instrumentation.addMonitor(monitor)
            try {
                ActivityScenario.launch(MainActivity::class.java).use { replay(item) }
            } finally {
                instrumentation.removeMonitor(monitor)
            }
        }
    }

    private fun replay(item: JSONObject) {
        val file = item.getString("file")
        val name = "QA $file ${System.nanoTime()}"
        val expected = listOf("kcal", "protein", "fat", "carbs").map { item.getDouble(it) }
        val grams = item.getDouble("grams")
        require(grams > 0.0)
        compose.waitUntil(15_000) {
            compose.onAllNodes(hasContentDescription("Добавить на обед")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Добавить на обед").performScrollTo().performClick()
        compose.onNodeWithText("Создать").performClick()
        compose.onNodeWithText("Считать этикетку").performScrollTo().performClick()
        compose.onNodeWithText("Открыть камеру").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Распознать").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Распознать").performClick()
        compose.waitUntil(60_000) {
            compose.onAllNodesWithText("Проверьте все распознанные значения по этикетке.").fetchSemanticsNodes().isNotEmpty()
        }
        val before = values()
        compose.onNodeWithText("Название").performScrollTo().performTextReplacement(name)
        val serving = item.getBoolean("serving")
        compose.onNodeWithText(if (serving) "На порцию" else "На 100").performScrollTo().performClick()
        compose.onNodeWithText("г").performScrollTo().performClick()
        if (serving) enter("Размер порции с этикетки, г", grams)
        for (i in labels.indices) if (before[i] != expected[i]) enter(labels[i], expected[i])
        enter("Порция, г", 50.0)
        val after = values()
        assertEquals(file, expected, after)
        val day = LocalDate.now().toString()
        val dao = DiaryDatabase.get(context).diaryDao()
        compose.onNodeWithText("Сохранить").performClick()
        compose.waitUntil(10_000) { runBlocking { dao.entriesBetween(day, day).any { it.name == name } } }
        val saved = runBlocking { dao.observeFoods().first().single { it.name == name } }
        val entry = runBlocking { dao.entriesBetween(day, day).single { it.name == name } }
        val per100 = listOf(saved.caloriesPer100, saved.proteinPer100, saved.fatPer100, saved.carbohydratePer100)
        val portion = listOf(entry.calories, entry.protein, entry.fat, entry.carbohydrate)
        assertEquals("lunch", entry.meal)
        assertEquals(50.0, entry.amount, 0.0)
        for (i in expected.indices) {
            assertEquals(file, expected[i] * 100 / grams, per100[i], 1e-6)
            assertEquals(file, expected[i] * 50 / grams, portion[i], 1e-6)
        }
        val row = JSONObject().put("file", file).put("before", JSONArray(before)).put("after", JSONArray(after))
            .put("per100", JSONArray(per100)).put("portion", JSONArray(portion))
        instrumentation.sendStatus(0, Bundle().apply { putString("savedLabel", row.toString()) })
    }

    private fun enter(label: String, number: Double) {
        val text = number.toString().removeSuffix(".0").replace('.', ',')
        compose.onNodeWithText(label).performScrollTo().performTextReplacement(text)
    }
}
