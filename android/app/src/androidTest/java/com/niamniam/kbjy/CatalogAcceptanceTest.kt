package com.niamniam.kbjy

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.niamniam.kbjy.data.RegionalSource
import com.niamniam.kbjy.data.StarterCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CatalogAcceptanceTest {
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
        if (asset != "recipes-072.tsv") assertEquals(total, expected.map { it.second }.distinct().size)

        val starter = StarterCatalog.load(context)
        val regional = RegionalSource.entries.map { StarterCatalog.loadRegional(context, it) }
        val report = InstrumentationRegistry.getArguments().getString("reportSearch") == "true"
        val misses = expected.filterNot { (query, expectedName) ->
            val search = StarterCatalog.Search(query)
            val basic = starter.filter { search.matches(it.name) }.sortedBy { search.rank(it.name) }.take(100)
            val recipes = regional.flatMap { search.regionalResults(it, true) }.map { it.food }
            val ranked = StarterCatalog.uniqueResults(basic + recipes).map { it.name }.sortedBy(search::rank)
            if (report) {
                InstrumentationRegistry.getInstrumentation().sendStatus(0, android.os.Bundle().apply {
                    putString("match", listOf(query, ranked.firstOrNull(), ranked.indexOf(expectedName) + 1).joinToString("\t"))
                })
            }
            expectedName in ranked.take(100)
        }
        assertTrue("Missing reviewed cards in $asset: $misses", misses.isEmpty())
    }
}
