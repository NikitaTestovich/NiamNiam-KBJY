package com.niamniam.kbjy

import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import com.niamniam.kbjy.scanner.ManualFoodEntry
import com.niamniam.kbjy.scanner.ManualFoodScreen
import com.niamniam.kbjy.scanner.LabelBasis
import com.niamniam.kbjy.scanner.LabelParser
import com.niamniam.kbjy.scanner.ParsedLabel
import com.niamniam.kbjy.scanner.confirmedLabelCells
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class ManualFoodScreenTest {
    @get:Rule val compose = createComposeRule()
    private val compactForm = Modifier.heightIn(max = 500.dp)

    @Test
    fun secondLabelCannotReuseProteinFromFirstLabel() {
        val label = mutableStateOf(ParsedLabel(LabelBasis.PER_100_GRAMS, 200.0, 17.0, 5.0, 20.0))
        var saved: ManualFoodEntry? = null
        compose.setContent {
            ManualFoodScreen(onSave = { saved = it }, modifier = compactForm, recognized = label.value)
        }
        compose.onNodeWithText("Название").performTextInput("Рыба")
        compose.onNodeWithText("Порция, г").performScrollTo().performTextInput("250")
        compose.onNodeWithText("17").assertExists()
        compose.runOnIdle { label.value = ParsedLabel(LabelBasis.PER_100_GRAMS, 120.0, null, 2.0, 10.0) }
        compose.onNodeWithText("17").assertDoesNotExist()
        compose.onNodeWithText("Сохранить").performClick()
        compose.runOnIdle { assertNull(saved) }
    }

    @Test fun unreadableSecondLabelDropsPreviousScanAndPreservesNameAndPortion() {
        val label = mutableStateOf(ParsedLabel(LabelBasis.PER_100_GRAMS, 212.0, 13.0, 2.0, 21.0))
        var saved: ManualFoodEntry? = null
        compose.setContent {
            ManualFoodScreen(onSave = { saved = it }, modifier = compactForm, recognized = label.value)
        }
        compose.onNodeWithText("Название").performTextInput("Новый товар")
        compose.onNodeWithText("Порция, г").performScrollTo().performTextInput("125")
        compose.runOnIdle { label.value = LabelParser.parse("Текст без заголовка") }
        for (old in listOf("212", "13", "2", "21")) compose.onNodeWithText(old).assertDoesNotExist()
        compose.onNodeWithText("Новый товар").assertExists()
        compose.onNodeWithText("125").assertExists()
        compose.onNodeWithText("Уточните, для какого количества указаны значения.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Сохранить").performClick()
        compose.runOnIdle { assertNull(saved) }
    }

    @Test fun flaggedAmountRequiresExplicitConfirmation() {
        var saved: ManualFoodEntry? = null
        val label = mutableStateOf<ParsedLabel?>(ParsedLabel(LabelBasis.PER_100_GRAMS, 420.0, 105.0, 0.0, 0.0))
        val restoration = androidx.compose.ui.test.junit4.StateRestorationTester(compose)
        restoration.setContent {
            ManualFoodScreen(onSave = { saved = it }, modifier = compactForm, recognized = label.value,
                onRecognitionApplied = { label.value = null })
        }
        compose.onNodeWithText("Название").performTextInput("Тест")
        compose.onNodeWithText("Порция, г").performScrollTo().performTextInput("100")
        compose.onNodeWithText("Сохранить").performClick()
        compose.runOnIdle { assertNull(saved) }
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Значение проверено").performScrollTo().performClick()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Значение проверено").assertDoesNotExist()
        compose.onNodeWithText("Сохранить").performClick()
        compose.runOnIdle { assertEquals(105.0, checkNotNull(saved).proteinPer100, 0.0) }
    }

    @Test fun englishReviewClearsAfterCorrectionAndRescan() {
        val label = mutableStateOf(ParsedLabel(LabelBasis.PER_100_GRAMS, 420.0, 105.0, null, 0.0))
        compose.setContent { ManualFoodScreen(onSave = {}, english = true, recognized = label.value) }
        val warning = "More than 100 g per 100 g. Check the label."
        val missing = compose.onNodeWithText("Value missing. Enter it from the label.")
        // Check visibility before the keyboard starts moving the focused field into view.
        missing.performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(warning).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Protein, g").performScrollTo().performTextReplacement("10")
        compose.onNodeWithText(warning).assertDoesNotExist()
        missing.assertExists()
        compose.runOnIdle { label.value = ParsedLabel(LabelBasis.PER_100_GRAMS, 40.0, 2.0, 0.0, 5.0) }
        compose.onNodeWithText("Value missing. Enter it from the label.").assertDoesNotExist()
    }

    @Test
    fun horizontalCellsKeepTotalCarbsAndDecimalEnergyWhenSaving() {
        val cells = listOf("Пищевая ценность 100 г продукта", "Белки\n7,0 г", "Жиры\n3,5 г",
            "Углеводы\n(в т.ч. сахароза)\n13,0г (10,0 г)", "469,5 кДж / 111,5 ккал")
        val second = cells.toMutableList().apply { set(3, "Углеводы\n13 г") }
        val label = requireNotNull(confirmedLabelCells(true, cells, second))
        var saved: ManualFoodEntry? = null
        compose.setContent { ManualFoodScreen(onSave = { saved = it }, modifier = compactForm, recognized = label) }
        compose.onNodeWithText("Название").performTextInput("Йогурт")
        compose.onNodeWithText("Порция, г").performScrollTo().performTextInput("150")
        compose.onNodeWithText("Сохранить").performClick()
        compose.runOnIdle {
            val entry = checkNotNull(saved)
            assertEquals(111.5, entry.caloriesPer100, 0.0)
            assertEquals(13.0, entry.carbsPer100, 0.0)
            assertEquals(3.5, entry.fatPer100, 0.0)
            assertEquals(150.0, entry.portion, 0.0)
        }
    }

    @Test
    fun conflictingProteinCellRequiresManualInputWithoutReplacingTotalFat() {
        val cells = listOf("Пищевая ценность продукта", "на 100 г", "Энергетическая ценность", "2196 кДж\n527 ккал",
            "Жиры\nиз которых насыщенные", "34 г\n2,4 г", "Углеводы\nиз которых сахара", "48 г\n<0,5 г",
            "Белки", "5,2 г")
        val second = cells.dropLast(1) + "52 г"
        val label = requireNotNull(confirmedLabelCells(false, cells, second))
        var saved: ManualFoodEntry? = null
        compose.setContent { ManualFoodScreen(onSave = { saved = it }, modifier = compactForm, recognized = label) }
        compose.onNodeWithText("Название").performTextInput("Печенье")
        compose.onNodeWithText("Порция, г").performScrollTo().performTextInput("30")
        compose.onNodeWithText("Сохранить").performClick()
        compose.runOnIdle { assertNull(saved) }
        compose.onNodeWithText("Белки, г").performScrollTo().performTextInput("5,2")
        compose.onNodeWithText("Сохранить").performClick()
        compose.runOnIdle {
            val entry = checkNotNull(saved)
            assertEquals(5.2, entry.proteinPer100, 0.0)
            assertEquals(34.0, entry.fatPer100, 0.0)
            assertEquals(48.0, entry.carbsPer100, 0.0)
        }
    }

    @Test
    fun appliesNewLabelWithoutLosingNameOrPortion() {
        var saved: ManualFoodEntry? = null
        val label = mutableStateOf<ParsedLabel?>(null)
        compose.setContent {
            ManualFoodScreen(onSave = { saved = it }, modifier = compactForm, recognized = label.value)
        }
        compose.onNodeWithText("Название").performTextInput("Рыба")
        compose.onNodeWithText("Порция, г").performScrollTo().performTextInput("250")
        compose.runOnIdle { label.value = ParsedLabel(LabelBasis.PER_100_GRAMS, 200.0, 10.0, 5.0, 20.0) }
        compose.onNodeWithText("Сохранить").performClick()
        compose.runOnIdle {
            val entry = checkNotNull(saved)
            assertEquals("Рыба", entry.name)
            assertEquals(250.0, entry.portion, 0.0)
            assertEquals(200.0, entry.caloriesPer100, 0.0)
        }
    }

    @Test
    fun editsAValueFromATwoColumnLabelBeforeSaving() {
        val label = LabelParser.parse(
            "Per serving  Per 100 g\nEnergy 100 kcal 200 kcal\nProtein 5 g 10 g\nFat 4 g 8 g\nCarbohydrates 11 g 22 g"
        )
        var saved: ManualFoodEntry? = null
        compose.setContent {
            ManualFoodScreen(onSave = { saved = it }, modifier = compactForm, recognized = label)
        }
        compose.onNodeWithText("Название").performTextInput("Тестовая этикетка")
        compose.onNodeWithText("Жиры, г").performScrollTo().performTextReplacement("7,5")
        compose.onNodeWithText("Порция, г").performScrollTo().performTextInput("50")
        compose.onNodeWithText("Сохранить").performClick()
        compose.runOnIdle {
            val entry = checkNotNull(saved)
            assertEquals(200.0, entry.caloriesPer100, 0.0)
            assertEquals(10.0, entry.proteinPer100, 0.0)
            assertEquals(7.5, entry.fatPer100, 0.0)
            assertEquals(22.0, entry.carbsPer100, 0.0)
        }
    }

    @Test
    fun convertsLabelValuesFromKnownServingWeight() {
        var saved: ManualFoodEntry? = null
        compose.setContent {
            ManualFoodScreen(
                onSave = { saved = it },
                modifier = compactForm,
                recognized = ParsedLabel(LabelBasis.PER_SERVING, 100.0, 5.0, 2.0, 10.0),
            )
        }
        compose.onNodeWithText("Название").performTextInput("Тест")
        compose.onNodeWithText("Размер порции с этикетки, г").performScrollTo().performTextInput("50")
        compose.onNodeWithText("Порция, г").performScrollTo().performTextInput("250")
        compose.onNodeWithText("Сохранить").performClick()
        compose.runOnIdle {
            val entry = checkNotNull(saved)
            assertEquals(200.0, entry.caloriesPer100, 0.0)
            assertEquals(10.0, entry.proteinPer100, 0.0)
        }
    }

    @Test
    fun rejectsEmptyValuesAndSavesEnteredPortion() {
        var saved: ManualFoodEntry? = null
        compose.setContent { ManualFoodScreen(onSave = { saved = it }, modifier = compactForm) }
        compose.onNodeWithText("Сохранить").performClick()
        compose.onNodeWithText("Укажите название, неотрицательные значения и порцию больше нуля.")
            .performScrollTo().assertIsDisplayed()
        assertNull(saved)
        compose.onNodeWithText("Название").performScrollTo().performTextInput("Тестовый продукт")
        compose.onNodeWithText("Калории, ккал").performScrollTo().performTextInput("200")
        compose.onNodeWithText("Белки, г").performScrollTo().performTextInput("10")
        compose.onNodeWithText("Жиры, г").performScrollTo().performTextInput("5")
        compose.onNodeWithText("Углеводы, г").performScrollTo().performTextInput("20")
        compose.onNodeWithText("Порция, г").performScrollTo().performTextInput("250")
        compose.onNodeWithText("Сохранить").performClick()
        compose.runOnIdle {
            val entry = checkNotNull(saved)
            assertEquals(250.0, entry.portion, 0.0)
            assertEquals(200.0, entry.caloriesPer100, 0.0)
        }
    }
}
