package com.niamniam.kbjy.scanner

import org.junit.Assert.*
import org.junit.Test

class LabelReviewTest {
    @Test fun codeHintRequiresAnEntirelyEmptyLabel() {
        val empty = ParsedLabel(null, null, null, null, null)
        assertTrue(empty.hasNoNutrition())
        listOf(empty.copy(basis = LabelBasis.PER_SERVING), empty.copy(calories = 0.0),
            empty.copy(protein = 0.0), empty.copy(fat = 0.0), empty.copy(carbs = 0.0),
            empty.copy(conflicts = setOf(LabelField.BASIS))).forEach { assertFalse(it.hasNoNutrition()) }
    }

    @Test fun flagsMissingAndAmbiguousValues() {
        val label = LabelParser.parse("на 100 г\nЭнергия 120 ккал\nБелки 5 г\nЖиры Зг\nУглеводы 20 г")
        assertEquals(setOf(LabelIssue(LabelField.FAT, IssueReason.MISSING)), reviewLabel(label))
        assertTrue(reviewLabel(label.copy(fat = 0.0)).isEmpty())
        val duplicate = LabelParser.parse("per 100 g\nProtein 3 g\nProtein 4 g\nFat 0 g")
        assertTrue(LabelIssue(LabelField.PROTEIN, IssueReason.CONFLICT) in reviewLabel(duplicate))
        val mixed = LabelParser.parse("Per serving  Per 100 g\nProtein 3 g\nFat 0 g 2 g")
        assertNull(mixed.protein)
        assertTrue(LabelIssue(LabelField.PROTEIN, IssueReason.CONFLICT) in reviewLabel(mixed))
        assertEquals(2.0, mixed.fat!!, 0.0)
        val ambiguous = LabelParser.parse("Per 100 g  Per 100 ml\nFat 4 g")
        assertTrue(LabelIssue(LabelField.BASIS, IssueReason.CONFLICT) in reviewLabel(ambiguous))
        assertTrue(LabelIssue(LabelField.BASIS, IssueReason.MISSING) in reviewLabel(LabelParser.parse("Protein 3 g")))
    }

    @Test fun considersBasisBeforeFlaggingExtremeValues() {
        val label = ParsedLabel(LabelBasis.PER_100_GRAMS, 445.0, 101.0, 2.0, 6.0)
        assertEquals(setOf(LabelIssue(LabelField.PROTEIN, IssueReason.RANGE)), reviewLabel(label))
        assertTrue(reviewLabel(label.copy(basis = LabelBasis.PER_SERVING)).isEmpty())
        assertTrue(reviewLabel(label.copy(basis = LabelBasis.PER_100_MILLILITERS)).isEmpty())
        assertTrue(reviewLabel(label.copy(protein = 100.0)).isEmpty())
    }
    @Test fun energyAdviceNeverChangesOcrAcceptanceOrGuessesMissingValues() {
        val label = ParsedLabel(LabelBasis.PER_100_GRAMS, 500.0, 5.0, 2.0, 10.0)
        assertTrue(label.energyMismatch())
        assertTrue(reviewLabel(label).isEmpty())
        assertEquals(500.0, label.calories!!, 0.0)
        assertFalse(label.copy(calories = 78.0).energyMismatch())
        assertFalse(label.copy(calories = 90.0).energyMismatch())
        assertFalse(label.copy(basis = null).energyMismatch())
        assertFalse(label.copy(fat = null).energyMismatch())
        assertFalse(label.copy(protein = 101.0).energyMismatch())
        assertFalse(label.copy(conflicts = setOf(LabelField.CARBS)).energyMismatch())
        assertTrue(label.copy(basis = LabelBasis.PER_SERVING, calories = 0.0).energyMismatch())
        assertFalse(label.copy(calories = 0.0, protein = 0.0, fat = 0.0, carbs = 0.0).energyMismatch())
    }
}
