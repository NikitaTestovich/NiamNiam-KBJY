package com.niamniam.kbjy

import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasStateDescription
import com.niamniam.kbjy.profile.AppTheme
import com.niamniam.kbjy.profile.NiamNiamTheme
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
import com.niamniam.kbjy.scanner.parseLabelWithRetry
import com.niamniam.kbjy.scanner.confirmedLabelCells
import com.niamniam.kbjy.scanner.confirmTableRows
import com.niamniam.kbjy.scanner.recoverLabelHeader
import com.niamniam.kbjy.scanner.safeForAutofill
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class ManualFoodScreenTest {
    @get:Rule val compose = createComposeRule()
    private val compactForm = Modifier.heightIn(max = 500.dp)

    private fun saveRecoveredLabel(label: ParsedLabel, corrections: Map<String, String>): ManualFoodEntry {
        var saved: ManualFoodEntry? = null
        compose.setContent { ManualFoodScreen(onSave = { saved = it }, modifier = compactForm, recognized = label) }
        compose.onNodeWithText("Название").performTextInput("Тестовая упаковка")
        compose.onNodeWithText("Порция, г").performScrollTo().performTextInput("75")
        if (corrections.isNotEmpty()) {
            compose.onNodeWithText("Сохранить").performClick()
            compose.runOnIdle { assertNull(saved) }
        }
        for ((field, value) in corrections) {
            compose.onNodeWithText(field).performScrollTo().performTextInput(value)
        }
        compose.onNodeWithText("Сохранить").performClick()
        return compose.runOnIdle { checkNotNull(saved) }
    }

    @Test
    fun recoveredFrenchColumnsSaveEnergyPerHundredGramsInsteadOfPerServing() {
        val text = "Valeurs nutritionnelles | Pour | Portion\nmoyennes 100g | 75g\n128 kcal | 96 kcal"
        val header = requireNotNull(recoverLabelHeader(text, text) { error("Header already present") })
        val label = header.confirmTableRows(text) { text.replace("75g", "75") }
        val saved = saveRecoveredLabel(label, mapOf("Белки, г" to "6", "Жиры, г" to "4", "Углеводы, г" to "17"))
        assertEquals(128.0, saved.caloriesPer100, 0.0)
        assertEquals(75.0, saved.portion, 0.0)
    }

    @Test
    fun multilingualRowsKeepConfirmedValuesWhileUserCorrectsDecimalConflict() {
        val text = "Nahrwerte pro 100g\nBrennwert / energy value / 1466 kd /\nvaleur énergétique: 346 kcal\n" +
            "Fett / fat / lipidos: 1,0 g\nKohlenhydrate / carbohydrate / hidratos de 70g\nEiweiß / protein / proteinas: 12,0g"
        val header = requireNotNull(recoverLabelHeader("Nahrwerte pro 100g", "Nahrwerte pro 100g") { error("Unexpected retry") })
        val label = header.confirmTableRows(text) { text.replace("12,0g", "1,2g") }
        val saved = saveRecoveredLabel(label, mapOf("Белки, г" to "12"))
        assertEquals(346.0, saved.caloriesPer100, 0.0)
        assertEquals(12.0, saved.proteinPer100, 0.0)
        assertEquals(1.0, saved.fatPer100, 0.0)
        assertEquals(70.0, saved.carbsPer100, 0.0)
    }

    @Test
    fun droppedDecimalRequiresCalorieCorrectionAndPreservesScannedMacros() {
        val label = ParsedLabel(LabelBasis.PER_100_GRAMS, 7477.0, 0.5, 82.5, 0.8).safeForAutofill()
        val saved = saveRecoveredLabel(label, mapOf("Калории, ккал" to "747,7"))
        assertEquals(747.7, saved.caloriesPer100, 0.0)
        assertEquals(0.5, saved.proteinPer100, 0.0)
        assertEquals(82.5, saved.fatPer100, 0.0)
        assertEquals(0.8, saved.carbsPer100, 0.0)
    }

    @Test
    fun damagedHeadingWithDisputedCaloriesRequiresManualEntry() {
        val raw = "Durchschnittliche Nahrwerte\nрго 1009\nBrennwert 604 kd / 144 kcal"
        val label = requireNotNull(recoverLabelHeader(raw, raw) {
            "Nahrwerte r\npro 100g\nBrennwert 604 kd / 14,4 kcal"
        })
        assertNull(label.calories)
        val saved = saveRecoveredLabel(label, mapOf(
            "Калории, ккал" to "144", "Белки, г" to "7", "Жиры, г" to "4", "Углеводы, г" to "20",
        ))
        assertEquals(144.0, saved.caloriesPer100, 0.0)
    }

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
    fun conflictingColumnUnitsRequireBasisEvenAfterManualEntry() {
        val label = LabelParser.parse("На 100 г | На порцию 50 мл\nЭнергия 200 ккал 100 ккал\nБелки 10 г 5 г")
        var saved: ManualFoodEntry? = null
        compose.setContent {
            ManualFoodScreen(onSave = { saved = it }, modifier = compactForm, suggestedName = "Тест", recognized = label)
        }
        val warning = "Заголовки не совпадают. Выберите нужную колонку."
        compose.onNodeWithText(warning).performScrollTo().assertIsDisplayed()
        for ((field, amount) in listOf("Калории, ккал" to "210", "Белки, г" to "11",
            "Жиры, г" to "6", "Углеводы, г" to "28", "Порция, г" to "75")) {
            compose.onNodeWithText(field).performScrollTo().performTextInput(amount)
        }
        compose.onNodeWithText("Сохранить").performClick()
        compose.runOnIdle { assertNull(saved) }
        compose.onNodeWithText("На 100").performScrollTo().performClick()
        compose.onNodeWithText(warning).assertDoesNotExist()
        compose.onNodeWithText("Сохранить").performClick()
        compose.runOnIdle {
            val entry = checkNotNull(saved)
            assertEquals(210.0, entry.caloriesPer100, 0.0)
            assertEquals(11.0, entry.proteinPer100, 0.0)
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
    private fun disputedProtein(): ParsedLabel {
        val text = "на 100 г\nБелки 6,5 г Жиры 10 г\nЭнергия 130 ккал"
        return parseLabelWithRetry(text, { error("English") }) { text.replace("6,5", "65") }
    }

    @Test fun comparesActualReadingsAcrossThemesAndSavesOnlyTheSelectedValue() {
        val theme = mutableStateOf(AppTheme.LIGHT)
        val english = mutableStateOf(false)
        val scan = mutableStateOf<ParsedLabel?>(disputedProtein())
        var saved: ManualFoodEntry? = null
        val restore = androidx.compose.ui.test.junit4.StateRestorationTester(compose)
        restore.setContent {
            NiamNiamTheme(theme.value) {
                ManualFoodScreen(onSave = { saved = it }, modifier = compactForm, catalogOnly = true,
                    suggestedName = "Test", recognized = scan.value, english = english.value,
                    onRecognitionApplied = { scan.value = null })
            }
        }
        compose.onNodeWithText("Белки · 6,5 г").performScrollTo().assertIsDisplayed()
        restore.emulateSavedInstanceStateRestore()
        for (mode in AppTheme.entries) for (en in listOf(false, true)) {
            compose.runOnIdle { theme.value = mode; english.value = en }
            compose.onNodeWithText(if (en) "Protein, g" else "Белки, г")
                .assert(hasStateDescription(if (en) "Check" else "Проверьте"))
            compose.onNodeWithText(if (en) "Protein · 6.5 g" else "Белки · 6,5 г").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(if (en) "Protein · 65 g" else "Белки · 65 г").performScrollTo().assertIsDisplayed()
        }
        compose.onNodeWithText("Carbohydrates, g").performScrollTo().performTextInput("3.5")
        compose.onNodeWithText("Save").performClick()
        compose.runOnIdle { assertNull(saved) }
        compose.onNodeWithText("Protein · 6.5 g").performScrollTo().performClick()
        compose.onNodeWithText("Protein · 65 g").assertDoesNotExist()
        compose.onNodeWithText("Protein, g").assert(hasStateDescription("Checked"))
        compose.onNodeWithText("Save").performClick()
        compose.runOnIdle { assertEquals(6.5, checkNotNull(saved).proteinPer100, 0.0) }
        compose.onNodeWithText("Protein, g").performScrollTo().performTextReplacement("7")
        compose.onNodeWithText("Protein, g").assert(hasStateDescription("Manual entry"))
    }

    @Test fun alternativesExpireWhenChangingBasisOrScanningAgain() {
        val scan = mutableStateOf(disputedProtein())
        compose.setContent { ManualFoodScreen(onSave = {}, recognized = scan.value) }
        val choice = compose.onNodeWithText("Белки · 65 г")
        choice.assertExists()
        compose.onNodeWithText("На порцию").performScrollTo().performClick()
        choice.assertDoesNotExist()
        compose.runOnIdle { scan.value = disputedProtein().copy(fat = 5.0) }
        choice.assertExists()
        compose.runOnIdle { scan.value = ParsedLabel(LabelBasis.PER_100_GRAMS, 120.0, null, 2.0, 10.0) }
        choice.assertDoesNotExist()
        compose.onNodeWithText("Белки, г").assert(hasStateDescription("Не прочитано"))
    }

    @Test fun energyAdviceIsAccessibleOptionalAndResetAfterEditing() {
        val theme = mutableStateOf(AppTheme.LIGHT)
        val english = mutableStateOf(false)
        var saved: ManualFoodEntry? = null
        compose.setContent {
            NiamNiamTheme(theme.value) {
                ManualFoodScreen(onSave = { saved = it }, english = english.value, catalogOnly = true,
                    suggestedName = "Test", recognized = ParsedLabel(LabelBasis.PER_100_GRAMS, 500.0, 5.0, 2.0, 10.0))
            }
        }
        for (mode in AppTheme.entries) for (en in listOf(false, true)) {
            compose.runOnIdle { theme.value = mode; english.value = en }
            compose.onNodeWithText(if (en) "Calories, kcal" else "Калории, ккал")
                .performScrollTo().assertIsDisplayed().assert(hasStateDescription(if (en) "Check" else "Проверьте"))
            compose.onNodeWithText(if (en) "Fat, g" else "Жиры, г")
                .assert(hasStateDescription(if (en) "Recognized" else "Распознано"))
        }
        compose.onNodeWithText("Save").performClick()
        compose.runOnIdle { assertEquals(500.0, checkNotNull(saved).caloriesPer100, 0.0) }
        compose.onNodeWithText("I checked the calories").performScrollTo().performClick()
        compose.onNodeWithText("Calories, kcal").assert(hasStateDescription("Checked"))
        compose.onNodeWithText("Fat, g").performScrollTo().performTextReplacement("3")
        compose.onNodeWithText("Fat, g").assert(hasStateDescription("Manual entry"))
        compose.onNodeWithText("Calories, kcal").assert(hasStateDescription("Check"))
        compose.onNodeWithText("Calories, kcal").performScrollTo().performTextReplacement("87")
        compose.onNodeWithText("I checked the calories").assertDoesNotExist()
    }
}
