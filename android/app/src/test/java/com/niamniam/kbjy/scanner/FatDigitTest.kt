package com.niamniam.kbjy.scanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FatDigitTest {
    private val label = "на 100 г\nЭнергия 120 ккал\nБелки 5 г\nЖиры Зг\nУглеводы 20 г"

    @Test fun neverSubstitutesALetterWithoutTwoDigitReadings() {
        val partial = LabelParser.parse(label)
        assertNull(partial.fat)
        assertEquals(partial.copy(fat = 3.0), partial.confirmFatDigit("3", "3"))
        for (invalid in listOf("З", "", "8", "33", "3 г", "0,3", "-3")) {
            assertEquals(partial, partial.confirmFatDigit("3", invalid))
            assertEquals(partial, partial.confirmFatDigit(invalid, "3"))
            assertEquals(partial, partial.confirmFatDigit(invalid, invalid))
        }
    }

    @Test fun requiresOneCompletePanelAndAnIsolatedAmbiguousAmount() {
        assertEquals(true, needsFatDigit(label))
        assertEquals(true, needsFatDigit(label.replace("Зг", "З г")))
        for (text in listOf(label.replace("100 г", "100 мл"), label.replace("на 100 г", "на порцию"),
            label + "\nЖиры Зг", label.replace("Белки 5 г", "Белки 5 г 2 г"),
            label.replace("Жиры", "Насыщенные жиры"), label.replace("5 г", "105 г"),
            label.replace("5 г", "г"), label.replace("Зг", "З мг")) +
            listOf("3", "0,З", "З.5", "1З", "<З", "З г 4", "З0").map { label.replace("Зг", "$it г") }) {
            assertEquals(text, false, needsFatDigit(text))
        }
    }

    @Test fun neverOverridesOtherReadingsOrConflicts() {
        val partial = LabelParser.parse(label)
        for (other in listOf(partial.copy(basis = LabelBasis.PER_SERVING), partial.copy(fat = 7.0),
            partial.copy(protein = null), partial.copy(conflicts = setOf(LabelField.FAT)),
            partial.copy(conflicts = setOf(LabelField.CARBS)), partial.copy(carbs = 101.0))) {
            assertEquals(other, other.confirmFatDigit("3", "3"))
        }
    }
}
