package com.niamniam.kbjy

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.niamniam.kbjy.data.RegionalSource
import com.niamniam.kbjy.data.StarterCatalog
import com.niamniam.kbjy.data.DiaryDatabase
import com.niamniam.kbjy.data.SearchHistory
import androidx.room.Room
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CatalogAcceptanceTest {
    @Test fun portionsAndDeletionChangeOrderOnlyForMatchingNutrition() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        StarterCatalog.load(context)
        val basic = StarterCatalog.loadBasicFoods(context).first().food
        val saved = basic.copy(id = 9, defaultPortion = 50.0)
        val edited = saved.copy(id = 10, fatPer100 = basic.fatPer100 + 1)
        val search = StarterCatalog.Search(basic.name.substringBefore(" / "))
        val db = Room.inMemoryDatabaseBuilder(context, DiaryDatabase::class.java).build()
        try {
            runBlocking {
                val dao = db.diaryDao()
                suspend fun firstCard() = listOf(edited, saved).sortedWith(
                    search.order(SearchHistory(dao.observeSearchUsage().first()))).first()
                assertEquals(saved, firstCard())
                dao.insert(saved.entry("2026-01-01", 75.0, "lunch"))
                dao.insert(edited.entry("2026-01-02", 23.1, "lunch"))
                assertEquals(saved, firstCard())
                val extra = dao.insert(edited.entry("2026-01-03", 132.7, "lunch"))
                assertEquals(edited, firstCard())
                dao.delete(extra)
                assertEquals(saved, firstCard())
            }
        } finally { db.close() }
    }

    @Test
    fun baselineProductQueriesFindTheReviewedCardsInBundledCatalogs() {
        verifyReviewedCatalog("basic-products-ru.tsv", total = 50)
    }

    @Test
    fun preparedDishSearchMeetsTheReleaseThreshold() {
        verifyReviewedCatalog("prepared-dishes-ru.tsv", total = 100)
    }

    @Test
    fun newRecipeQueriesFindTheExpectedCardsInBothLanguages() {
        verifyReviewedCatalog("recipes-072.tsv", total = 111)
    }

    @Test
    fun browsingIncludesRecipesBeyondTheSearchLimit() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val recipes = StarterCatalog.loadRegional(context, RegionalSource.NIAMNIAM_RECIPES)
        assertTrue(recipes.size > 100)
        val browse = StarterCatalog.Search("  ")
        val dishes = browse.regionalResults(recipes, true)
        assertEquals(recipes.size, dishes.size)
        assertEquals(recipes.last().id, dishes.last().id)
        assertTrue(browse.regionalResults(recipes, false).isEmpty())
    }

    @Test fun assembledRecipesAreSearchableInBothLanguages() {
        verifyReviewedCatalog("recipes-075.tsv", total = 60)
    }

    @Test fun expandedRecipesAreSearchableInBothLanguages() {
        verifyReviewedCatalog("recipes-075-expanded.tsv", total = 540)
    }

    @Test fun thirdRecipeBatchIsSearchableInBothLanguages() {
        verifyReviewedCatalog("recipes-075-final.tsv", total = 400)
    }

    @Test fun additionalFiveHundredAreSearchableInBothLanguages() {
        verifyReviewedCatalog("recipes-075-thousand.tsv", total = 1000)
    }

    @Test fun newRecipesHaveNoMatchingProductTitlesInEitherLanguage() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val words = Regex("""[\p{L}\d]+""")
        val skip = setOf("с", "со", "и", "на", "из", "в", "with", "and", "in", "of", "the")
        fun titles(name: String) = name.split(" / ").map { title ->
            words.findAll(title.substringBefore(" · ").lowercase().replace('ё', 'е'))
                .map { it.value }.filterNot { it in skip }.sorted().toList()
        }
        val all = StarterCatalog.loadRegional(context, RegionalSource.NIAMNIAM_RECIPES)
        val products = StarterCatalog.currentFoods(StarterCatalog.load(context), listOf(all)).flatMap { titles(it.name) }.toSet()
        val recipes = all.drop(166)
        assertEquals(1000, recipes.size)
        for (recipe in recipes) {
            assertTrue(recipe.food.name, titles(recipe.food.name).none { it in products })
        }
    }

    private fun verifyReviewedCatalog(asset: String, total: Int) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val expected = InstrumentationRegistry.getInstrumentation().context.assets
            .open(asset).bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.map { line ->
                    val (query, name) = line.split('\t', limit = 2)
                    query to name
                }.toList()
            }
        assertEquals(total, expected.size)
        assertEquals(total, expected.map { it.first }.distinct().size)
        if (asset.startsWith("recipes-075")) {
            assertEquals(total / 2, expected.map { it.second }.distinct().size)
            assertTrue(expected.groupBy { it.second }.values.all { it.size == 2 })
        } else if (asset != "recipes-072.tsv") assertEquals(total, expected.map { it.second }.distinct().size)

        val regional = RegionalSource.entries.map { StarterCatalog.loadRegional(context, it) }
        val starter = StarterCatalog.currentFoods(StarterCatalog.load(context), regional)
        val report = InstrumentationRegistry.getArguments().getString("reportSearch") == "true"
        val misses = expected.filterNot { (query, expectedName) ->
            val search = StarterCatalog.Search(query)
            val order = search.order()
            val basic = starter.filter { search.matches(it.name) }.sortedWith(order).take(100)
            val recipes = regional.flatMap { search.regionalResults(it, true) }.map { it.food }
            val ranked = StarterCatalog.uniqueResults(basic + recipes).sortedWith(order).map { it.name }
            if (report) {
                InstrumentationRegistry.getInstrumentation().sendStatus(0, android.os.Bundle().apply {
                    val top = ranked.take(100)
                    putString("duplicates", (top.size - top.distinct().size).toString())
                    putString("match", listOf(query, ranked.firstOrNull(), ranked.indexOf(expectedName) + 1).joinToString("\t"))
                })
            }
            expectedName in ranked.take(100)
        }
        assertTrue("Missing reviewed cards in $asset: $misses", misses.isEmpty())
    }
}
