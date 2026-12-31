package com.niamniam.kbjy.scanner

import org.junit.Assert.*
import org.junit.Test

class LabelConsensusTest {
    private val grams = LabelBasis.PER_100_GRAMS
    private val raw = ParsedLabel(grams, null, null, null, 149.0)
    private val first = "на 100 г\nБелки 2,5 г Углеводы 14 г\nЭнергия 270 кДж/65 ккал"

    @Test fun lostCalorieDecimalCannotPrefillOrOfferThousandsPerHundredGrams() {
        val label = ParsedLabel(grams, 7477.0, 0.5, 82.5, 0.8)
        val conflict = label.copy(calories = null, conflicts = setOf(LabelField.CALORIES))
        assertEquals(conflict, label.safeForAutofill())
        val printed = label.copy(calories = 747.7)
        assertEquals(printed, printed.safeForAutofill())
        assertEquals(conflict, printed.checkDecimalShift(label).safeForAutofill())
        assertEquals(conflict, label.checkDecimalShift(printed).safeForAutofill())
        val limit = label.copy(calories = 1000.0)
        assertEquals(limit, limit.safeForAutofill())
        for (basis in listOf(LabelBasis.PER_SERVING, LabelBasis.PER_100_MILLILITERS)) {
            val other = label.copy(basis = basis)
            assertEquals(other, other.safeForAutofill())
        }
    }

    @Test fun excludesImpossibleMacrosEvenWithoutRetriesButPreservesPortions() {
        val safe = raw.safeForAutofill()
        assertNull(safe.carbs)
        assertEquals(setOf(LabelIssue(LabelField.CARBS, IssueReason.CONFLICT)),
            reviewLabel(safe).filter { it.field == LabelField.CARBS }.toSet())
        for (basis in listOf(LabelBasis.PER_SERVING, LabelBasis.PER_100_MILLILITERS)) {
            val portion = raw.copy(basis = basis)
            assertEquals(portion, portion.safeForAutofill())
        }
        assertEquals(ParsedLabel(grams, 149.0, null, null, 100.0, setOf(LabelField.PROTEIN, LabelField.FAT)),
            ParsedLabel(grams, 149.0, 130.0, 107.0, 100.0).safeForAutofill())
    }

    @Test fun fillsOnlyCorroboratedMissingFieldsAndNeverRepairs149ByGuessing() {
        val safe = raw.safeForAutofill()
        assertEquals(safe.copy(calories = 65.0, protein = 2.5),
            safe.fillConfirmed(first, first.replace("14 г", "-140 г")))
        for (bad in listOf("на порцию", "на ломтик", "на 100 мл", "на 100 г на порцию", "")) {
            assertEquals(safe, safe.fillConfirmed(first, first.replace("на 100 г", bad)))
        }
        assertEquals(safe, safe.fillConfirmed(first, first.replace("65", "6,5")))
        assertEquals(safe.copy(calories = 65.0), safe.fillConfirmed(first, first.replace("2,5", "25")))
        val zero = first.replace("2,5", "0")
        assertNull(safe.fillConfirmed(zero, zero).protein)
    }

    @Test fun decimalShiftOrZeroInARetryRequiresManualReview() {
        val text = "на 100 г\nБелки 6,5 г Жиры 10 г\nЭнергия 130 ккал"
        for (alternative in listOf("65", "0")) {
            val label = parseLabelWithRetry(text, { error("English") }) { text.replace("6,5", alternative) }
            assertEquals(ParsedLabel(grams, 130.0, null, 10.0, null, setOf(LabelField.PROTEIN),
                mapOf(LabelField.PROTEIN to listOf(6.5, alternative.toDouble()))), label)
        }
    }

    @Test fun conflictingOrAbsentValuesAreNeverInventedByRepeatedReads() {
        val safe = raw.safeForAutofill()
        val existing = safe.copy(calories = 55.0, protein = 3.0)
        assertEquals(existing, existing.fillConfirmed(first, first))
        assertEquals(safe, safe.fillConfirmed(first.substringBefore("Энергия"), first))
        assertEquals(safe, safe.fillConfirmed(first.replace("65", "0"), first))
        val serving = safe.copy(basis = LabelBasis.PER_SERVING)
        assertEquals(serving, serving.fillConfirmed(first, first))
        val confirmed = safe.copy(calories = 65.0, protein = 3.0)
        assertEquals(confirmed, confirmed.fillConfirmed(first, first))
        val original = ParsedLabel(grams, 650.0, 0.0, 1.0, 65.0)
        val changed = original.checkDecimalShift(ParsedLabel(grams, 65.0, 5.0, 10.0, 6.5))
        assertEquals(setOf(LabelField.CALORIES, LabelField.PROTEIN, LabelField.FAT, LabelField.CARBS), changed.conflicts)
        assertEquals(ParsedLabel(grams, null, null, null, null, changed.conflicts, mapOf(
            LabelField.CALORIES to listOf(650.0, 65.0), LabelField.PROTEIN to listOf(0.0, 5.0),
            LabelField.FAT to listOf(1.0, 10.0), LabelField.CARBS to listOf(65.0, 6.5))), changed)
    }

    @Test fun neverOffersOutOfRangeOrAmbiguousReadings() {
        val label = raw.copy(carbs = 14.9)
        val retry = raw.copy(carbs = 1.49)
        assertEquals(label, label.checkDecimalShift(retry.copy(basis = LabelBasis.PER_SERVING)))
        assertTrue(label.copy(basis = null).checkDecimalShift(retry).alternatives.isEmpty())
        assertTrue(label.checkDecimalShift(raw).alternatives.isEmpty())
        assertTrue(raw.checkDecimalShift(label).alternatives.isEmpty())
        for (field in listOf(LabelField.BASIS, LabelField.CARBS)) {
            assertTrue(label.checkDecimalShift(retry.copy(conflicts = setOf(field))).alternatives.isEmpty())
            assertTrue(label.copy(conflicts = setOf(field)).checkDecimalShift(retry).alternatives.isEmpty())
        }
        assertTrue(label.checkDecimalShift(label.copy(carbs = 15.0)).alternatives.isEmpty())
        assertEquals(listOf(14.9, 1.49), label.checkDecimalShift(retry).alternatives[LabelField.CARBS])
    }

    @Test fun requiresTwoCompleteReadingsOfOneGridWithAnExplicitHeader() {
        val grid = "Пищевая ценность на 100 г продукта\nБелки 13.0 г\nЖиры 2г\nУглеводы 72.0 г\nЭнергетическая ценность 1510 кДж 360 ккал"
        assertEquals(ParsedLabel(grams, 360.0, 13.0, 2.0, 72.0), confirmedGrid(grid, grid))
        for (bad in listOf(grid.replace("72.0", "7,2"), grid.replace("100 г", "100 мл"),
                grid.replace("2г", "2:"), grid.replace("2г", "2г 5г"), grid.replace("360", "36"),
                grid.replace("100 г", "100 г на порцию"), grid.substringAfter('\n'))) {
            assertNull(confirmedGrid(grid, bad))
        }
        assertNull(confirmedGrid(grid.replace("72.0", "720"), grid.replace("72.0", "720")))
        assertNull(confirmedGrid(grid.substringAfter('\n'), grid))
    }

    @Test fun aDrinkRequiresTheSameStandaloneCarbRowAndEnergyInBothPasses() {
        val drink = ParsedLabel(LabelBasis.PER_100_MILLILITERS, 47.0, null, null, null)
        val sparse = "Пищевая ценность 100 мл\nУглевод\n\n11.8 г\n47 ккал"
        val contrast = "Углеводы 11,8 г\nКалорийность 197 кДж (47 ккал)"
        assertEquals(drink.copy(carbs = 11.8), drink.confirmDrink(sparse, contrast))
        for (bad in listOf("на 100 г\n$contrast", "на порцию\n$contrast", "$contrast\nУглеводы 1 г",
                contrast.replace("11,8", "118"), contrast.replace("47", "48"), contrast.replace("11,8", "белки 11,8"),
                contrast.replace("11,8", "11,8 г 7"), contrast.replace("11,8", "0"))) {
            assertEquals(drink, drink.confirmDrink(sparse, bad))
        }
        assertEquals(drink, drink.confirmDrink(sparse.replace("мл", "г"), contrast))
        assertEquals(drink, drink.confirmDrink(sparse.replace("47", "ЗО0"), contrast))
        for (invalid in listOf(drink.copy(basis = grams), drink.copy(calories = null), drink.copy(carbs = 12.0),
                drink.copy(conflicts = setOf(LabelField.CARBS)))) {
            assertEquals(invalid, invalid.confirmDrink(sparse, contrast))
        }
        for (amount in listOf("0", "118", "О8", "11/8")) {
            assertEquals(drink, drink.confirmDrink(sparse.replace("11.8", amount), contrast.replace("11,8", amount)))
        }
    }
}
