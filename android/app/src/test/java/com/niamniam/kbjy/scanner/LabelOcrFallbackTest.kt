package com.niamniam.kbjy.scanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.fail
import org.junit.Test

class LabelOcrFallbackTest {
    @Test fun noFullImageRetryWithoutAnyValueToCompare() {
        for (text in listOf(
            "На 100 г\nБелки —\nЖиры —", "Пищевая ценность в 100 г продукта",
            "Аминокислотный состав, мг на 100 г сухого продукта",
            "Per 100 g\nProtein --", "Per serving\nCalories --",
            "Per 100 ml\nServing size unknown",
        )) {
            val primary = LabelParser.parse(text)
            assertNotNull(text, primary.basis)
            assertEquals(text, primary, parseLabelWithRetry(text, ::unexpectedRead) { unexpectedRead() })
        }
    }

    @Test fun aSingleValueStillNeedsTheDecimalShiftCheck() {
        val result = parseLabelWithRetry("На 100 г\nЖиры 55 г", ::unexpectedRead) {
            "На 100 г\nЖиры 5,5 г"
        }
        assertNull(result.fat)
        assertEquals(setOf(LabelField.FAT), result.conflicts)
        assertEquals(listOf(55.0, 5.5), result.alternatives[LabelField.FAT])
    }

    @Test fun retainsEnglishRetryWhenBothColumnHeadingsAreVisible() {
        val text = "Per 100 g  Serving (30 g)"
        var calls = 0
        val result = parseLabelWithRetry(text, { calls++; "Per 100 g  Per serving (30 g)" }) { unexpectedRead() }
        assertEquals(1, calls)
        assertEquals(LabelParser.parse(text), result)
    }

    private val cropped = "100 г продукта содержат: —\nбелка - 1 г.\nжира - 10 г,\nнеразборчиво\nалорийность - 122 ккал."
    private val partial = ParsedLabel(LabelBasis.PER_100_GRAMS, null, 1.0, 10.0, null)
    private val clear = "100 гпродукта содержат:\nбелка-1 о\nжира - 10°\nуглеводов -7г\nКалорийность - 122 ккал."

    @Test fun damagedTitleAloneCannotSupplyCaloriesOrCarbohydrates() {
        assertEquals(partial, LabelParser.parse(cropped))
        val passes = mutableListOf<Boolean>()
        val result = partial.recoverProductRows(cropped) { enlarged ->
            passes += enlarged
            if (enlarged) clear.replace("10°", "109 |") else clear
        }
        assertEquals(listOf(false, true), passes)
        assertEquals(partial.copy(carbs = 7.0, calories = 122.0), result)
        val complete = clear.replace("белка-1 о", "белка - 1 г").replace("10°", "10 г")
        assertEquals(result, partial.recoverProductRows(cropped) { complete })
        assertEquals(0.0, partial.recoverProductRows(cropped) { complete.replace("-7г", "-0г") }.carbs)
        assertEquals(7.5, partial.recoverProductRows(cropped) { clear.replace("-7г", "— 7,5 г") }.carbs)
        assertEquals(partial, partial.recoverProductRows(cropped) {
            if (it) error("Unnecessary second retry") else cropped
        })
    }

    @Test fun bothReadingsMustMatchTheOriginalEnergyAndAnyLegibleMacros() {
        for (invalid in listOf(
            clear.replace("-7г", "-17г"), clear.replace("-7г", "-107г"), clear.replace("-7г", "7%"),
            clear.replace("122", "12,2"), clear.replace("ккал", "кДж"), clear + "\n300 ккал",
            clear.replace("100 г", "100 мл"), clear + "\nна порцию", clear + "\n100 г продукта содержат:",
            clear + "\nуглеводы 7 г", clear.replace("углеводов", "сахаров"),
            clear.replace("белка-1 о", "белка - 11 г"), clear.replace("10°", "1,0 г"),
            clear.replace("10°", "1 г 10 г"), clear.replace("Калорийность", "на 50 г\nКалорийность"),
            "углеводов -7г\nКалорийность - 122 ккал.\n100 г продукта содержат:"
        )) {
            assertEquals(invalid, partial, partial.recoverProductRows(cropped) { if (it) invalid else clear })
        }
    }

    @Test fun avoidsUnnecessaryRetriesAndPreservesConflicts() {
        for (label in listOf(partial.copy(basis = LabelBasis.PER_SERVING), partial.copy(calories = 122.0),
            partial.copy(carbs = 7.0), partial.copy(protein = null), partial.copy(fat = null),
            partial.copy(conflicts = setOf(LabelField.CARBS)))) {
            assertEquals(label, label.recoverProductRows(cropped) { error("Unexpected OCR") })
        }
        for (raw in listOf(clear, cropped.replace("122", "0"), cropped + "\nуглеводов 8 г",
            cropped + "\n200 ккал", cropped.replace("100 г продукта содержат:", "На 100 г"))) {
            assertEquals(partial, partial.recoverProductRows(raw) { error("Unexpected OCR") })
        }
    }

    @Test fun requiresConfirmationForAnIsolatedIntegerNextToConflictingAmounts() {
        val header = "Пищевая ценность в 100 г продукта\n"
        val row = "белки 55 г жиры 10 г, улеводы 65 г"
        fun read(retry: String, raw: String = row) =
            parseLabelWithRetry(header + raw, ::unexpectedRead) { retry }
        val conflict = ParsedLabel(LabelBasis.PER_100_GRAMS, null, null, null, null,
            setOf(LabelField.PROTEIN, LabelField.FAT))
        for (retry in listOf("", "На порцию\nБелки 55 г", header + row,
                header + "Белки 5,5 г", header + "Жиры 55 г")) {
            assertEquals(conflict, read(retry))
        }
        assertEquals(55.0, read(header + "Белки 55 г").protein)
        assertEquals(5.5, read("", row.replace("55", "5,5")).protein)
        assertEquals(5.0, read("", row.replace("55", "5")).protein)
        assertEquals(55.0, read("", "белки 55 г").protein)
        assertEquals(55.0, read("", "Энергия 400 ккал\n$row").protein)
        assertNull(read("", "жиры 25 г белки 5 г 6 г").fat)
        assertNull(read("", "углеводы 65 г белки 5 г 6 г").carbs)
    }

    @Test fun requiresTwoMatchingCompleteTablesAndTheOriginalEnergyToRecoverALostHeader() {
        val raw = "жиры 7 г, углеводы 60 г\nценность - 380 ккал"
        val table = "Пищевая ценность в 100 г\nбелки 13 г, жиры 7 г, углеводы 60 г\nэнергетическая\nценность - 380 ккал"
        fun recover(first: String, second: String) = recoverMissingHeader(raw) { if (it == 800) first else second }
        assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, 380.0, 13.0, 7.0, 60.0), recover(table, table))
        for (different in listOf(table.replace("13 г", "15 г"), table.replace("100 г", "100 мл"))) {
            assertNull(recover(table, different))
        }
        for (bad in listOf(table.replace("380", "580"), table.replace("13 г", "130 г"),
                table.replace("13 г", "13"), table.replace("100 г", "100 г на порцию"))) {
            assertNull(recover(bad, bad))
        }
        for (unknown in listOf("380 ккал", raw + "\n200 ккал", "На 100 г\n" + raw, "На порцию\n" + raw)) {
            assertNull(recoverMissingHeader(unknown) { unexpectedRead() })
        }
    }


    @Test fun acceptsOnlyACompleteSecondTableWithTheSameEnergyAndBasisWhenMacrosWereLost() {
        val header = "Пищевая ценность в 100 г продукта\nЭнергетическая ценность 360 ккал"
        val table = "$header\nБелки 13 г\nЖиры 6,5 г\nУглеводы 58 г"
        fun read(retry: String) = parseLabelWithRetry(header, ::unexpectedRead) { mode ->
            assertEquals(RussianPass.EVEN_LIGHTING, mode)
            retry
        }
        assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, 360.0, 13.0, 6.5, 58.0), read(table))
        for (retry in listOf(table.replace("360", "380"), table.replace("100 г", "100 мл"),
                table.replace("58 г", "58"), table.replace("58 г", "158 г"))) {
            assertEquals(LabelParser.parse(header), read(retry))
        }
    }

    @Test fun preservesConflictingHeadersAndRowsDuringContrastRecovery() {
        val header = "Пищевая ценность в 100 г продукта\nЭнергетическая ценность 360 ккал"
        val duplicate = "$header\nБелки 11 г\nБелки 13 г"
        val full = "$header\nБелки 13 г\nЖиры 6,5 г\nУглеводы 58 г"
        assertEquals(LabelParser.parse(duplicate), parseLabelWithRetry(duplicate, ::unexpectedRead) { full })
        val ambiguous = "$header\nна порцию"
        assertEquals(LabelParser.parse(ambiguous), parseLabelWithRetry(ambiguous, ::unexpectedRead, { unexpectedRead() }))
    }

    @Test fun corroboratesRussianNutrientsWhenTheHeaderDoesNotStartWithNa() {
        val text = "100 гпродукта содержат: белка - 11, жира - 10 г, углеводов - 7 г. Калорийность - 122 ккал."
        val second = text.replace("11,", "1 г,")
        assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, 122.0, 1.0, 10.0, 7.0),
            parseLabelWithRetry(text, ::unexpectedRead) { second })
        assertNull(parseLabelWithRetry(text, ::unexpectedRead) { second.replace("122", "125") }.protein)
    }

    private val incompleteEnglish = "per 100 g\nEnergy 120 kcal\nProtein 5 g\nFat 3 a"
    private val incompleteRussian = "на 100 г\nЭнергия 120 ккал\nБелки 5 г\nЖиры Зг\nУглеводы 20 г"

    @Test
    fun fillsMissingFieldFromAnAgreeingEnglishPass() {
        val result = parseLabelWithRetry(incompleteEnglish, readRussian = { unexpectedRead() }, readEnglish = {
            "per 100 g\nProtein 5 g\nFat 3 g"
        })
        assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, 120.0, 5.0, 3.0, null), result)
    }

    @Test
    fun leavesTheMissingValueEmptyWhenTheRetryCannotBeCorroborated() {
        for (retry in listOf(
            "per 100 ml\nEnergy 120 kcal\nFat 3 g",
            "per 100 g\nEnergy 120 kcal\nProtein 6 g\nFat 3 g",
            "per 100 g\nFat 3 g",
        )) {
            val result = parseLabelWithRetry(incompleteEnglish, { retry }, { unexpectedRead() })
            assertEquals(LabelParser.parse(incompleteEnglish), result)
            assertNull(result.fat)
        }
    }

    @Test
    fun skipsRetryWhenTheLabelIsCompleteOrHasNoUsableLanguageMarker() {
        for (text in listOf(
            "per 100 g\nEnergy 120 kcal\nProtein 5 g\nFat 3 g\nCarbohydrates 20 g",
            "на 100 г\nЭнергия 120 ккал\nБелки 5 г\nЖиры 3 г\nУглеводы 20 г",
            "per serving and per 100 g\nEnergy 120 kcal",
            "Цена 100 г\nЭнергия 120 ккал",
        )) {
            assertEquals(LabelParser.parse(text), parseLabelWithRetry(text, ::unexpectedRead, { unexpectedRead() }))
        }
    }

    @Test
    fun fillsRussianFatWhenTheSmallerImageReadsADigitAndCorroboratesOtherNutrients() {
        val result = parseLabelWithRetry(incompleteRussian, ::unexpectedRead) {
            "на 100 г\nЭнергия 120 ккал\nБелки 5 г\nЖиры 3 r\nУглеводы 20 r"
        }
        assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, 120.0, 5.0, 3.0, 20.0), result)
        assertNull(LabelParser.parse(incompleteRussian.replace("Зг", "3 r")).fat)
    }

    @Test
    fun leavesRussianFatBlankForLettersConflictingValuesOrAnAmbiguousQuantity() {
        for (retry in listOf(
            "на 100 г\nЭнергия 120 ккал\nБелки 5 г\nЖиры З г",
            "на 100 г\nЭнергия 120 ккал\nБелки 6 г\nУглеводы 20 г\nЖиры 3 r",
            "на 100 мл\nЭнергия 120 ккал\nБелки 5 г\nЖиры 3 r",
            "на 100 г\nБелки 5 г\nЖиры 3 r",
            "на 100 г\nЭнергия 120 ккал\nБелки 5 г\nЖиры 3 r 5 г",
        )) {
            assertEquals(LabelParser.parse(incompleteRussian), parseLabelWithRetry(incompleteRussian, ::unexpectedRead) { retry })
        }
    }

    @Test fun fillsEachMissingFieldButNeverResolvesDuplicateRowsByGuessing() {
        val fields = listOf("Energy 165 kcal", "Protein 5 g", "Fat 5 g", "Carbohydrates 25 g")
        fun text(rows: List<String>) = "per 100 g\n" + rows.joinToString("\n")
        val expected = ParsedLabel(LabelBasis.PER_100_GRAMS, 165.0, 5.0, 5.0, 25.0)
        for (row in fields) {
            val partial = text(fields - row)
            assertEquals(expected, parseLabelWithRetry(partial, { text(fields) }, { unexpectedRead() }))
            val ambiguous = text(fields + row.replace("5", "6"))
            val result = parseLabelWithRetry(ambiguous, { text(fields) }, { unexpectedRead() })
            assertEquals(LabelParser.parse(ambiguous), result)
            assertEquals(1, result.conflicts.size)
        }
    }

    private fun unexpectedRead(): String {
        fail("Unexpected second OCR pass")
        return ""
    }
}
