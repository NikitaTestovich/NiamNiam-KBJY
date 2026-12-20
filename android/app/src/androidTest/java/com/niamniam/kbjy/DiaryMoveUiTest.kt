package com.niamniam.kbjy

import android.content.Context
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.niamniam.kbjy.data.*
import com.niamniam.kbjy.diary.DiaryEntryEditor
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class DiaryMoveUiTest {
    @get:Rule val compose = createComposeRule()
    private val date = LocalDate.of(2025, 1, 1)
    private val previous = date.minusDays(1)
    private val juice = DiaryEntry(15, date.toString(), "breakfast", "Сок", 200.0, "мл", 90.0, 1.0, 0.0, 21.5, 200.0)

    @Test fun movingDrinkUpdatesBothDaysOnce(): Unit = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), DiaryDatabase::class.java).build()
        try {
            val dao = db.diaryDao()
            dao.insert(juice)
            val a = previous.toString()
            val b = date.toString()
            assertEquals(listOf(DailyCaloriesTotal(b, 90.0)), dao.observeDailyCalories(a, b).first())
            val moved = juice.movedTo(previous, "lunch")
            dao.update(moved)
            assertTrue(dao.observeDay(b).first().isEmpty())
            assertEquals(listOf(moved), dao.observeDay(a).first())
            assertEquals(listOf(DailyCaloriesTotal(a, 90.0)), dao.observeDailyCalories(a, b).first())
            val dinner = moved.movedTo(previous, "dinner")
            dao.update(dinner)
            assertEquals(listOf(dinner), dao.entriesBetween(a, b))
            dao.delete(juice.id)
            assertTrue(runCatching { dao.update(moved) }.exceptionOrNull() is IllegalStateException)
            assertTrue(dao.entriesBetween(a, b).isEmpty())
        } finally { db.close() }
    }

    @Test fun fluidPreviewUsesTheChosenLanguageAndHidesInsignificantZeros() {
        val english = androidx.compose.runtime.mutableStateOf(false)
        val amount = juice.copy(amount = 250.5, drinkMl = 250.5)
        compose.setContent { DiaryEntryEditor(amount, english.value, {}, {}) }
        compose.onNodeWithText("Жидкость: 250,5 мл").assertExists()
        compose.runOnIdle { english.value = true }
        compose.onNodeWithText("Fluid: 250.5 ml").assertExists()
        compose.onNodeWithText("Amount (ml)").performScrollTo().performTextReplacement("300")
        compose.onNodeWithText("Fluid: 300 ml").assertExists()
    }

    @Test fun dateAndMealSurviveRecreationWithoutRoundingTheOriginalVolume() {
        val entry = juice.copy(amount = 200.1234, drinkMl = 175.3245, calories = 95.12345)
        val saved = AtomicReference<DiaryEntry>()
        val state = StateRestorationTester(compose)
        state.setContent { DiaryEntryEditor(entry, false, {}, { saved.set(it) }) }
        compose.onNodeWithTag("move-previous").performClick()
        compose.onNodeWithText("Обед").performClick()
        state.emulateSavedInstanceStateRestore()
        assertNull(saved.get())
        compose.onNodeWithText("Обед").assertIsSelected()
        compose.onNodeWithText("Сохранить").performClick()
        compose.waitUntil(5000) { saved.get() != null }
        assertEquals(entry.copy(date = previous.toString(), meal = "lunch"), saved.get())
    }

    @Test fun changedPortionAndMealRetryTogetherAfterStorageFailure() {
        val attempts = java.util.concurrent.atomic.AtomicInteger()
        val saved = AtomicReference<DiaryEntry>()
        val pending = kotlinx.coroutines.CompletableDeferred<Unit>()
        compose.setContent {
            DiaryEntryEditor(juice, true, {}, {
                if (attempts.incrementAndGet() == 1) error("Storage unavailable")
                pending.await()
                saved.set(it)
            })
        }
        compose.onNodeWithTag("move-previous").performClick()
        compose.onNodeWithText("Dinner").performClick()
        compose.onNodeWithText("Amount (ml)").performScrollTo().performTextReplacement("300")
        compose.submitDiaryEdit("Save")
        compose.waitUntil(5000) { compose.onAllNodesWithText("Could not save. Try again.").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, attempts.get())
        assertNull(saved.get())
        compose.submitDiaryEdit("Save")
        compose.onNodeWithText("Save").assertIsNotEnabled()
        pending.complete(Unit)
        compose.waitUntil(5000) { saved.get() != null }
        assertEquals(2, attempts.get())
        assertEquals(juice.copy(date = previous.toString(), meal = "dinner", amount = 300.0, calories = 135.0,
            protein = 1.5, carbohydrate = 32.25, drinkMl = 300.0), saved.get())
    }

    @Test fun mealChoicesUseAvailableWidthAndRespectFontScale() {
        compose.setContent {
            androidx.compose.foundation.layout.Column {
                listOf(1f, 1.5f).forEach { scale ->
                    val base = androidx.compose.ui.platform.LocalDensity.current
                    androidx.compose.runtime.CompositionLocalProvider(
                        androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(base.density, scale)
                    ) {
                        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.requiredWidth(370.dp)) {
                            androidx.compose.foundation.layout.Column {
                                com.niamniam.kbjy.diary.EntryDestination(date, false, false, {}, "lunch")
                            }
                        }
                    }
                }
            }
        }
        fun top(label: String, index: Int) = compose.onAllNodesWithText(label)[index].fetchSemanticsNode().boundsInRoot.top
        assertEquals(top("Завтрак", 0), top("Перекус", 0), 0.1f)
        assertTrue(top("Завтрак", 1) < top("Перекус", 1))
    }

    @Test fun cancelWaterDateChangeKeepsOriginalAndHidesMeals() {
        val water = juice.copy(meal = WATER_MEAL, name = "Вода", calories = 0.0, protein = 0.0, carbohydrate = 0.0)
        var dismissed = false
        compose.setContent { DiaryEntryEditor(water, false, { dismissed = true }, { error("Unexpected update") }) }
        compose.onNodeWithTag("move-previous").performClick()
        compose.onNodeWithText("Обед").assertDoesNotExist()
        compose.onNodeWithText("Отмена").performClick()
        compose.runOnIdle { assertTrue(dismissed) }
    }
}
