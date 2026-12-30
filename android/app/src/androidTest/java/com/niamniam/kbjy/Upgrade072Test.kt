package com.niamniam.kbjy

import android.os.Bundle
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import com.niamniam.kbjy.data.*
import com.niamniam.kbjy.profile.*
import java.time.LocalDate
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** Run prepare on the isolated 0.70 APK, then verify on the upgraded installation. */
class Upgrade072Test {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val day = "2026-12-19"
    private val profile = Profile(Sex.FEMALE, 33, 174.0, 73.0, 1.375, AppLanguage.RUSSIAN, AppTheme.LIGHT)
    private val goal = DailyGoal(2100.0, 110.0, 65.0, 220.0, 2000.0)
    private val weight = WeightMeasurement(1, day, 72.75)
    private val juice = Food(1, "Тестовый сок", "мл", 45.0, 0.5, 0.0, 10.75, 200.0, true, FoodSource.LOCAL_LABEL)
    private val recipe = juice.copy(id = 2, name = "Тестовый рецепт", source = FoodSource.LOCAL_RECIPE)
    private val shared = juice.copy(id = 3, name = "Общий сок", source = FoodSource.SHARED_CATALOG, sourceRecordId = "qa072")
    private val barcode = "2000000000015"
    private val rows = listOf(
        DiaryEntry(1, day, "breakfast", juice.name, 200.0, "мл", 90.0, 1.0, 0.0, 21.5, 200.0),
        DiaryEntry(2, day, WATER_MEAL, "Вода", 250.0, "мл", 0.0, 0.0, 0.0, 0.0, 250.0),
        DiaryEntry(3, day, "lunch", recipe.name, 125.0, "мл", 56.25, 0.625, 0.0, 13.4375, 125.0),
    )

    @Test
    @DemoDataCommand
    fun checkInstallation() {
        check(context.packageName == "com.niamniam.kbjy.v072qa")
        val mode = InstrumentationRegistry.getArguments().getString("upgrade072")
        require(mode == "prepare" || mode == "verify")
        val database = DiaryDatabase.get(context)
        val diary = database.diaryDao()
        val catalog = database.downloadedCatalogDao()
        val recipes = database.recipeDao()
        val weights = WeightDatabase.get(context).weightDao()
        val profiles = ProfileStore(context)
        val date = LocalDate.parse(day)
        runBlocking {
            check(database.openHelper.readableDatabase.version == 10)
            if (mode == "prepare") {
                database.withTransaction {
                    if (diary.observeFoods().first().isEmpty() && diary.latestEntryDate() == null) {
                        listOf(juice, recipe, shared).forEach { diary.insertFood(it) }
                        diary.insertBarcode(FoodBarcode(barcode, juice.id))
                        recipes.replaceComposition(recipe.id, 200.0, listOf(RecipeIngredient(juice, 200.0)))
                        catalog.insertDownload(DownloadedCatalogFood("qa072", shared.id))
                        catalog.saveState(CatalogState(revision = 1))
                        diary.insertEntries(rows)
                    }
                }
                if (weights.observeAll().first().isEmpty()) weights.insert(weight)
                if (profiles.load() == null) profiles.save(profile, goal, date)
            }
            assertEquals(rows, diary.entriesBetween(day, day))
            assertEquals(juice, diary.findByBarcode(barcode))
            assertEquals(recipe, diary.findFood(recipe.id))
            assertEquals(RecipeRecord(recipe.id, 200.0), recipes.observeRecipe(recipe.id).first())
            val ingredient = recipes.observeIngredients(recipe.id).first().single()
            assertEquals(200.0, ingredient.amount, 0.0)
            assertEquals(juice.id, ingredient.sourceFoodId)
            assertEquals(listOf(shared), catalog.installed())
            assertEquals(1L, catalog.revision())
            check(catalog.lastAppliedAtMillis() == null)
            check(database.favoriteDao().observeKeys().first().isEmpty())
            assertEquals(listOf(weight), weights.observeAll().first())
            assertEquals(ProfileState(profile, listOf(DatedGoal(date, goal))), profiles.load())
        }
    }

    @Test
    @DemoDataCommand
    fun measureBundledSearch() {
        val start = android.os.SystemClock.elapsedRealtime()
        val names = StarterCatalog.load(context).map { it.name } +
            RegionalSource.entries.flatMap { source -> StarterCatalog.loadRegional(context, source).map { it.food.name } }
        val loadMs = android.os.SystemClock.elapsedRealtime() - start
        val queries = listOf("basic-products-ru.tsv", "prepared-dishes-ru.tsv").flatMap { asset ->
            instrumentation.context.assets.open(asset).bufferedReader().useLines { lines ->
                lines.map { it.substringBefore('\t') }.toList()
            }
        }
        assertEquals(150, queries.size)
        val timings = List(4) {
            var found = 0
            val elapsed = measureTimeMillis {
                for (query in queries) {
                    val search = StarterCatalog.Search(query)
                    if (names.filter(search::matches).minByOrNull(search::rank) != null) found++
                }
            }
            "$found/150 in $elapsed ms"
        }
        instrumentation.sendStatus(0, Bundle().apply {
            putString("report", "Cards: ${names.size}. Loaded in $loadMs ms. Warmup: ${timings.first()}. Measured: ${timings.drop(1)}")
        })
    }
}
