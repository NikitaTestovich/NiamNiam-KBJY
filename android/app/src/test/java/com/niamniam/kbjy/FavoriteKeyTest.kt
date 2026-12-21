package com.niamniam.kbjy

import com.niamniam.kbjy.data.*
import org.junit.Assert.*
import org.junit.Test

class FavoriteKeyTest {
    private val soup = Food(4, "Суп", "г", 40.0, 1.0, 2.0, 5.0, source = FoodSource.LOCAL_RECIPE)

    @Test fun savedPortionAndEditedRecipeAreDifferentCases() {
        val original = soup.copy(id = 0, source = FoodSource.NIAMNIAM_REFERENCE_RECIPE, sourceRecordId = "soup")
        val saved = original.copy(id = 4, defaultPortion = 250.0, defaultIsDrink = true)
        assertTrue(saved.isSavedCopyOf(original))
        assertFalse(saved.copy(name = "Щи").isSavedCopyOf(original))
        assertFalse(saved.copy(caloriesPer100 = 80.0).isSavedCopyOf(original))
    }

    @Test fun favoriteKeySurvivesLocaleAndRename() {
        assertEquals(soup.favoriteKey(), soup.copy(name = "Soup").favoriteKey())
        assertNotEquals(soup.favoriteKey(), soup.copy(id = 5).favoriteKey())
        val builtIn = soup.copy(id = 0, source = FoodSource.USDA_FNDDS, sourceRecordId = "4")
        assertNotEquals(soup.favoriteKey(), builtIn.favoriteKey())
        assertNotEquals(builtIn.favoriteKey(), builtIn.copy(source = FoodSource.FNDDS_INGREDIENT).favoriteKey())
        assertEquals(builtIn.favoriteKey(), builtIn.copy(name = "Soup").favoriteKey())
        assertNull(soup.copy(id = 0).favoriteKey())
        val shared = soup.copy(source = FoodSource.SHARED_CATALOG, sourceRecordId = "proposal-2")
        assertEquals(shared.favoriteKey(), shared.copy(id = 12, name = "Soup").favoriteKey())
    }
}
