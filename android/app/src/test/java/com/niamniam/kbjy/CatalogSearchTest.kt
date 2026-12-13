package com.niamniam.kbjy

import com.niamniam.kbjy.data.StarterCatalog
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogSearchTest {
    @Test fun reorderedWholeTitleBeatsLongerPrefixButKeepsExactTitleFirst() {
        val search = StarterCatalog.Search("  масло   подсолнечное ")
        val oil = "Подсолнечное масло / Sunflower oil"
        assertTrue(search.matches(oil))
        assertTrue(search.rank("Масло подсолнечное") < search.rank(oil))
        assertTrue(search.rank(oil) < search.rank("Масло подсолнечное рафинированное · Бренд"))
        assertTrue(StarterCatalog.rank("Sunflower oil", "oil sunflower") <
            StarterCatalog.rank("Oil sunflower refined", "oil sunflower"))
        assertFalse(search.matches("Масло сливочное"))
    }

    @Test fun savedPortionWinsOverTheIdenticalBuiltInFood() {
        val rice = com.niamniam.kbjy.data.Food(name = "Рис", unit = "г", caloriesPer100 = 130.0,
            proteinPer100 = 2.0, fatPer100 = 0.1, carbohydratePer100 = 28.0, sourceRecordId = "2708408")
        val saved = rice.copy(id = 12, defaultPortion = 150.0)
        val edited = saved.copy(id = 13, caloriesPer100 = 135.0)
        org.junit.Assert.assertEquals(listOf(saved, edited), StarterCatalog.uniqueResults(listOf(saved, rice, edited)))
    }

    @Test
    fun aliasesAndRankingPreferTheFoodToAnIngredientInTheTitle() {
        assertTrue(StarterCatalog.matches("Свёкла сырая", "буряк"))
        assertTrue(StarterCatalog.matches("Рис бурый", "коричневый рис"))
        assertTrue(StarterCatalog.matches("Рисовая лапша варёная", "лапша из риса"))
        assertTrue(StarterCatalog.rank("Молоко цельное / Milk, whole", "молоко цельное") <
            StarterCatalog.rank("Сгущённое молоко цельное", "молоко цельное"))
        assertTrue(StarterCatalog.rank("Рис белый", "рис") < StarterCatalog.rank("Хлебцы с рисом", "рис"))
    }
    @Test
    fun findsRussianWordsInAnyOrderAndIgnoresYoDifference() {
        assertTrue(StarterCatalog.matches("Рис белый варёный без жира", "вареный рис"))
        assertFalse(StarterCatalog.matches("Рис белый варёный без жира", "рис сухой"))
    }
}
