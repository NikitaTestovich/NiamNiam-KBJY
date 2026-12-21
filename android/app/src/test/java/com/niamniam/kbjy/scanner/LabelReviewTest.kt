package com.niamniam.kbjy.scanner

import org.junit.Assert.*
import org.junit.Test

class LabelReviewTest {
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
}
