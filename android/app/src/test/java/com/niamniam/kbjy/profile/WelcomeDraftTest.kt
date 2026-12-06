package com.niamniam.kbjy.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WelcomeDraftTest {
    private val details = WelcomeDraft(
        step = 2,
        language = AppLanguage.RUSSIAN,
        sex = Sex.MALE,
        age = "30",
        height = "180",
        weight = "80",
        activity = 1.2,
        calories = "2100",
    )

    @Test
    fun mandatoryStepsRequireExplicitChoicesAndValidDetails() {
        val initial = WelcomeDraft()
        assertFalse(initial.canAdvance())
        assertFalse(initial.copy(language = AppLanguage.ENGLISH).canAdvance())
        assertTrue(initial.copy(language = AppLanguage.ENGLISH, sex = Sex.FEMALE).canAdvance())
        assertFalse(details.copy(activity = null).canAdvance())
        assertFalse(details.copy(age = "0").canAdvance())
        assertFalse(details.copy(height = "NaN").canAdvance())
        assertFalse(details.copy(weight = "-5").canAdvance())
        assertFalse(details.copy(calories = "Infinity").canAdvance())
        assertTrue(details.canAdvance())
        assertEquals(2136.0, requireNotNull(details.estimatedMaintenance), 0.01)
    }

    @Test
    fun optionalStepsKeepCaloriesAndDistinguishSkippedMacrosFromZero() {
        val water = details.copy(step = 3)
        assertFalse(water.canAdvance())
        assertTrue(water.copy(water = "1500,5").canAdvance())
        val macros = water.copy(step = 4)
        assertFalse(macros.canAdvance())
        val skipped = requireNotNull(macros.goal(skipMacros = true))
        assertEquals(2100.0, skipped.calories, 0.01)
        assertNull(skipped.waterMl)
        assertFalse(skipped.hasMacroGoals)
        val zero = requireNotNull(macros.copy(protein = "0", fat = "0", carbs = "0", water = "1500,5").goal())
        assertTrue(zero.hasMacroGoals)
        assertEquals(0.0, requireNotNull(zero.proteinTarget), 0.01)
        assertEquals(1500.5, requireNotNull(zero.waterMl), 0.01)
    }

    @Test
    fun percentModeRequiresAGramEquivalentForAPerfectTotal() {
        val macros = details.copy(step = 4, macroMode = MacroMode.PERCENT, protein = "30", fat = "30", carbs = "39")
        assertFalse(macros.canAdvance())
        val goal = requireNotNull(macros.copy(carbs = "40").goal())
        assertEquals(MacroMode.PERCENT, goal.macroMode)
        assertEquals(157.5, goal.protein, 0.01)
        assertEquals(70.0, goal.fat, 0.01)
        assertEquals(210.0, goal.carbohydrate, 0.01)
    }

    @Test
    fun switchingUnitsRestoresEachSeparatelyEnteredDraft() {
        val grams = details.copy(step = 4, protein = "100", fat = "60", carbs = "200")
        val percents = grams.switchMacroMode(MacroMode.PERCENT).copy(protein = "25", fat = "30", carbs = "35")
        assertEquals(90.0, requireNotNull(percents.percentTotal), 0.01)
        assertFalse(percents.canAdvance())
        val restored = percents.switchMacroMode(MacroMode.GRAMS)
        assertEquals(listOf("100", "60", "200"), listOf(restored.protein, restored.fat, restored.carbs))
        assertEquals(percents, restored.switchMacroMode(MacroMode.PERCENT))
    }
}
