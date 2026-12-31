package com.niamniam.kbjy.scanner

import org.junit.Assert.*
import org.junit.Test

class LabelTableRowsTest {
    @Test fun noEnlargementForOtherUnitsConflictsOrInsufficientEvidence() {
        val partial = base.copy(calories = 346.0, carbs = 70.0)
        fun skip(label: ParsedLabel, first: String = named, second: String = named) {
            assertEquals(label, label.retryMissingUnits(first, second) { error("Unexpected OCR retry") })
        }
        skip(partial.copy(basis = LabelBasis.PER_100_MILLILITERS))
        skip(partial.copy(calories = null))
        skip(partial.copy(carbs = null))
        skip(partial.copy(protein = 12.0))
        skip(partial.copy(fat = 1.0))
        skip(partial.copy(conflicts = setOf(LabelField.PROTEIN)))
        skip(partial, second = named.replace("1,09", "1,0 g"))
        skip(partial, first = named.replace("1,09", "1,0"))
    }

    @Test fun enlargedReadingsMustAgreeOnPrintedUnitsAndEveryExistingValue() {
        val partial = base.copy(calories = 346.0, carbs = 70.0)
        val whole = named.replace("1,09", "1,0 g").replace("12,0", "12,0g")
        val initial = named.replace("12,0", "12,09")
        val result = partial.retryMissingUnits(initial, named) { whole }
        assertEquals(partial.copy(fat = 1.0, protein = 12.0), result)
        for (bad in listOf(whole.replace("1,0 g", "1,09"), whole.replace("12,0g", "1,2g"),
                whole.replace("70g", "7g"), whole.replace("346 kcal", "36 kcal"),
                whole.replace("100g", "100ml"), whole + "\nper serving", whole + "\nProtein 9g")) {
            assertEquals(bad, partial, partial.retryMissingUnits(initial, named) { if (it == 2000) whole else bad })
        }
        for (bad in listOf(initial.replace("1,09", "10,09"), initial.replace("12,09", "<12,09"),
                initial.replace("12,09", "12,09 5g"), initial.replace("Fett", "davon Fett"),
                initial + "\nEiweiß 11g", initial.replace("1,09", "1,0 g"))) {
            assertEquals(bad, partial, partial.retryMissingUnits(bad, named) { whole })
        }
        assertEquals(partial, partial.retryMissingUnits(whole, named) { error("not needed") })
        assertEquals(result, result.retryMissingUnits(initial, named) { error("already complete") })
    }
    private val base = ParsedLabel(LabelBasis.PER_100_GRAMS, null, null, null, null)
    private val columns = "Valeurs nutritionnelles | Pour | Portion\nmoyennes 100g | 75g\n128 kcal | 96 kcal"
    private val horizontal = "Valeurs nutritionnelles\nEnergie Glucides Protéines\nPour 100g [523k}/124kcal| 33g | 12g\nPar tranche de 40 g | 209 kJ / 50 kcal"
    private val named = "Nahrwerte pro 100g\nBrennwert / energy value / 1466 kd /\nvaleur énergétique: 346 kcal\nFett / fat / lipidos: 1,09\nKohlenhydrate / carbohydrate / hidratos de 70g\nEiweiß / protein / proteinas: 12,0"

    @Test fun requiresTheSameTwoCaloriesAndChecksPortionWeight() {
        val result = base.confirmTableRows(columns.replace("75g", "75")) { columns }
        assertEquals(base.copy(calories = 128.0), result)
        for (retry in listOf(columns.replace("75g", "50g"), columns.replace("128", "182"),
                columns.replace("96", "69"), columns.replace("75g", "75ml"),
                columns.replace("100g | 75g", "75g | 100g"), columns.replace("96 kcal", ""),
                columns.replace("100g", "100ml"), "$columns | 32 kcal", "$columns\n$columns")) {
            assertEquals(base, base.confirmTableRows(columns) { retry })
        }
        for (bad in listOf(columns.replace("96", "99"), columns.replace("75g", "75"),
                columns.replace("128", "12,8"), columns.replace("96", "0"))) {
            assertEquals(base, base.confirmTableRows(bad) { bad })
        }
    }

    @Test fun followsTheHundredGramRowAndStopsBeforeTheServing() {
        val wrapped = horizontal.replace("100g ", "100g\n\n")
        assertEquals(base.copy(calories = 124.0), base.confirmTableRows(horizontal) { wrapped })
        for (bad in listOf(horizontal.replace("124kcal", "kcal"), horizontal.replace("100g", "100ml"),
                horizontal.replace("124kcal", "24kcal"), horizontal.replace("124kcal", "124kJ"),
                horizontal.replace("Pour 100g", "Pour 100g de viande"), horizontal.replace("124kcal", "124kcal 50kcal"))) {
            assertEquals(base, base.confirmTableRows(horizontal) { bad })
        }
    }

    @Test fun doesNotGuessTheUnitOrDecimalFromSimilarLookingDigits() {
        val result = base.confirmTableRows(named) { named.replace("12,0", "12,09") }
        assertEquals(base.copy(calories = 346.0, carbs = 70.0), result)
        val full = named.replace("1,09", "1,0 g").replace("12,0", "12,0g")
        assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, 346.0, 12.0, 1.0, 70.0),
            base.confirmTableRows(full) { full })
        val changed = named.replace("70g", "7,0 g")
        assertEquals(base.copy(calories = 346.0), base.confirmTableRows(named) { changed })
        for (bad in listOf(named.replace("100g", "100ml"), "$named\nper serving", named.replace("346", "36"),
                "$named\nEnergy 110 kcal", named.replace("346 kcal", "346 kJ"))) {
            assertEquals(base, base.confirmTableRows(named) { bad })
        }
        for (bad in listOf("70 g 4 g", "<70 g", "1/70g", "1. 70g", "700g", "0g")) {
            val text = named.replace("70g", bad)
            assertNull(base.confirmTableRows(text) { text }.carbs)
        }
    }

    @Test fun skipsRetriesForInvalidUnknownOrAlreadyFilledLabels() {
        for (label in listOf(base.copy(basis = LabelBasis.PER_SERVING), base.copy(calories = 10.0),
                base.copy(conflicts = setOf(LabelField.BASIS)), base.copy(protein = 1.0))) {
            assertEquals(label, label.confirmTableRows(named) { error("unexpected retry") })
        }
        for (text in listOf("Масса 100 г", "Energie 164 kcal", "Nahrwerte pro 100g\nFett 4 g")) {
            assertEquals(base, base.confirmTableRows(text) { error("unexpected retry") })
        }
    }

    @Test fun neverCombinesDifferentTablesDuplicateRowsOrUnboundedValues() {
        val huge = "9".repeat(400)
        for (text in listOf(columns.replace("75g", "0g"), columns.replace("128", "0"),
                columns.replace("75g", huge + "g"), columns.replace("128", huge),
                columns.replace("96", huge), "$columns\n1 kcal", named.replace("346", huge),
                named.replace("346", "0"), named.replace("valeur énergétique", "sodium"))) {
            assertEquals(base, base.confirmTableRows(text) { text })
        }
        assertEquals(base, base.confirmTableRows(horizontal) { columns })
        assertEquals(base, base.confirmTableRows(columns) { columns.replace("75g", "50g").replace("96", "64") })
        val whole = named.replace("1,09", "1,0 g").replace("12,0", "12,0g")
        val duplicate = "$whole\nProtein 5 g\nFat 10g\nCarbohydrates 55 g"
        assertEquals(base.copy(calories = 346.0), base.confirmTableRows(whole) { duplicate })
        val alternatives = whole.replace("1,0 g", "1,1 g").replace("12,0g", "12,1g")
        assertEquals(base.copy(calories = 346.0, carbs = 70.0), base.confirmTableRows(whole) { alternatives })
    }
}
