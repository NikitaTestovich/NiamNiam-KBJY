package com.niamniam.kbjy

import com.niamniam.kbjy.data.StarterCatalog
import com.niamniam.kbjy.data.SearchHistory
import com.niamniam.kbjy.data.SearchUsage
import com.niamniam.kbjy.data.Food
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogSearchTest {
    @Test fun allDishWordsBeatExtraIngredientsEvenWhenConnectorsAreOmitted() {
        val lentils = StarterCatalog.Search("lentils couscous carrots")
        val dish = "Чечевица с кускусом и морковью / Lentils with couscous and carrots"
        assertTrue(lentils.rank(dish) < lentils.rank("Couscous with lentils, carrots and onions"))
        assertTrue(lentils.rank("Lentils couscous carrots") < lentils.rank(dish))
        val spinach = StarterCatalog.Search("шпинат киноа грибами")
        assertTrue(spinach.rank("Шпинат с киноа и грибами") <
            spinach.rank("Киноа со шпинатом, грибами и сметаной"))
        val rice = StarterCatalog.Search("рис курицей горошком")
        assertTrue(rice.rank("Рис с курицей, горошком") < rice.rank("Рис с курицей и горошком без соли"))
        assertTrue(rice.rank("Рис с курицей и горошком") < rice.rank("Рис с курицей / Rice с горошком"))
    }

    @Test fun usageBreaksTiesWithoutOverridingBetterTextOrLinkedCodes() {
        val exact = Food(1, "Milk", "ml", 40.0, 3.0, 1.0, 5.0)
        val rare = exact.copy(id = 2, name = "Milk A")
        val popular = exact.copy(id = 3, name = "Milk B")
        val history = SearchHistory(listOf(SearchUsage("Milk B", "ml", 40.0, 3.0, 1.0, 5.0, 7)))
        val search = StarterCatalog.Search("milk")
        val foods = listOf(rare, popular, exact)
        org.junit.Assert.assertEquals(listOf(exact, popular, rare), foods.sortedWith(search.order(history)))
        org.junit.Assert.assertEquals(rare, foods.sortedWith(search.order(history, setOf(2L))).first())
        org.junit.Assert.assertEquals(0, history.count(popular.copy(unit = "g")))
        org.junit.Assert.assertEquals(0, history.count(popular.copy(proteinPer100 = 4.0)))
        org.junit.Assert.assertEquals(7, history.count(popular.copy(fatPer100 = 1.0000001)))
        org.junit.Assert.assertEquals(0, SearchHistory(emptyList()).count(popular))
    }

    @Test fun decimalFatAndBrandWorkAcrossLocales() {
        val name = "Молоко 2,5 % · Ферма / Milk 2.5% · Farm"
        for (query in listOf("ферма 2.5", "2,5% milk", "farm 2,5 %", "молоко 2.5%")) {
            assertTrue(query, StarterCatalog.matches(name, query))
        }
        for (wrong in listOf("12,5%", "2.55%", "2%", "5%")) {
            assertFalse(StarterCatalog.matches("Молоко $wrong", "молоко 2.5"))
        }
        assertFalse(StarterCatalog.matches("Молоко 2,5%", "5%"))
        assertTrue(StarterCatalog.Search(" 3850 ").codeFragment == "3850")
        for (query in listOf("123", "milk 1234", "2.5%", "123456789012345")) {
            assertTrue(StarterCatalog.Search(query).codeFragment == null)
        }
    }

    @Test fun oneTypoRanksAfterLiteralMatchesAndNeverChangesDigits() {
        val name = "Молоко 2,5% · Ферма"
        for (query in listOf("молко", "молокко", "малоко", "молкоо", "ферма молко 2.5")) {
            assertTrue(query, StarterCatalog.matches(name, query))
        }
        assertTrue(StarterCatalog.matches("Chicken breast", "chikcen"))
        assertFalse(StarterCatalog.matches(name, "малоко фрема"))
        assertFalse(StarterCatalog.matches(name, "молоко 2.6"))
        assertFalse(StarterCatalog.matches("рис", "лис"))
        assertTrue(StarterCatalog.rank("Каша · Молко", "молко") < StarterCatalog.rank(name, "молко"))
    }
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
