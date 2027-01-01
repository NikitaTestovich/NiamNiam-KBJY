package com.niamniam.kbjy

import android.os.Build
import android.os.Bundle
import androidx.test.platform.app.InstrumentationRegistry
import com.niamniam.kbjy.data.*
import com.niamniam.kbjy.profile.*
import com.niamniam.kbjy.update.CatalogUpdates
import com.niamniam.kbjy.update.parseCatalogSnapshot
import com.niamniam.kbjy.update.verifyCatalog
import java.time.LocalDate
import java.util.Base64
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** Compile this same fixture against both local versions. Excluded from the ordinary suite. */
class Upgrade073Test {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val day = "2026-12-19"
    private val profile = Profile(Sex.FEMALE, 34, 168.0, 62.4, 1.375, AppLanguage.ENGLISH, AppTheme.FOREST)
    private val goal = DailyGoal(2100.0, 100.0, 70.0, 250.0, 2000.0)
    private val weight = WeightMeasurement(1, day, 62.4)
    private val juice = Food(11, "Яблочный сок / Apple juice", "ml", 45.0, 0.5, 0.0, 10.75,
        defaultPortion = 250.0, defaultIsDrink = true, source = FoodSource.LOCAL_LABEL)
    private val recipe = juice.copy(id = 12, name = "Напиток", source = FoodSource.LOCAL_RECIPE)
    private val codes = listOf("4006381333931", "96385074")
    private val entry = DiaryEntry(5, day, "lunch", juice.name, 250.0, "ml", 112.5, 1.25, 0.0, 26.875, 250.0)
    private val appliedAt = 1_798_000_000_000L

    @Test @DemoDataCommand fun verify() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        val mode = args.getString("acceptance")
        val migration078 = mode == "seed075" || mode == "verify078"
        val migration075 = mode == "seed073" || mode == "verify075" || migration078
        val seed = mode == "seed" || mode == "seed073" || mode == "seed075"
        check(migration075 || mode in listOf("seed", "upgraded", "clean"))
        check(Build.MODEL.contains("sdk", ignoreCase = true))
        val id = when {
            migration075 -> "upgrade075"
            mode == "clean" -> "clean073"
            else -> "accept073rev2"
        }
        check(context.packageName == "com.niamniam.kbjy.$id")
        val version = when (mode) {
            "seed" -> "0.72"
            "verify075", "seed075" -> "0.75"
            "verify078" -> "0.78"
            else -> "0.73"
        }
        val installed = context.packageManager.getPackageInfo(context.packageName, 0)
        assertEquals(version, installed.versionName)
        if (migration078) {
            @Suppress("DEPRECATION")
            assertEquals(if (seed) 9 else 10, installed.versionCode)
        }
        val store = ProfileStore(context)
        val db = DiaryDatabase.get(context)
        val diary = db.diaryDao()
        val catalog = db.downloadedCatalogDao()
        val recipes = db.recipeDao()
        val favorites = db.favoriteDao()
        val weights = WeightDatabase.get(context).weightDao()
        if (migration075) {
            assertEquals(if (seed && !migration078) 9 else 10, db.openHelper.readableDatabase.version)
            verifyBundledCatalog(seed, migration078, version)
        }
        if (seed || mode == "clean") {
            check(store.load() == null && diary.observeFoods().first().isEmpty())
            check(diary.observeDay(day).first().isEmpty() && weights.observeAll().first().isEmpty())
            check(recipes.observeRecipeFoodIds().first().isEmpty() && favorites.observeKeys().first().isEmpty())
            check(catalog.revision() == null && catalog.installed().isEmpty() && catalog.lastAppliedAtMillis() == null)
            check(catalog.proposalIds().isEmpty())
            check(codes.all { diary.findByBarcode(it) == null })
            check(!context.getSharedPreferences("catalog-updates", 0).contains("catalog-session"))
            if (mode == "clean") return@runBlocking
        }
        // Verify the exact local revision before feeding it to the normal offline update path.
        val key = context.assets.open("catalog-public-key.txt").bufferedReader().use { it.readText() }
        val body = verifyCatalog(
            Base64.getDecoder().decode(requireNotNull(args.getString("catalog"))),
            requireNotNull(args.getString("signature")), key,
        )
        val snapshot = parseCatalogSnapshot(body)
        check(snapshot.revision == 2L && snapshot.foods.size == 8)
        val updates = CatalogUpdates(db, now = { appliedAt }) { body }
        val shared = snapshot.foods.mapIndexed { index, card -> card.food.copy(id = recipe.id + 1 + index) }
        val keys = listOf(juice, recipe, shared.first()).map { requireNotNull(it.favoriteKey()) } +
            if (migration075) listOf(FavoriteKey(FoodSource.NIAMNIAM_REFERENCE_RECIPE.name, "bread-with-butter"))
            else emptyList()
        val history = if (migration075) listOf(
            recipe.entry("2026-12-18", 100.0, "breakfast"),
            DiaryEntry(date = day, meal = WATER_MEAL, name = "Вода", amount = 175.0, unit = "ml",
                calories = 0.0, protein = 0.0, fat = 0.0, carbohydrate = 0.0, drinkMl = 175.0),
        ).mapIndexed { i, row -> row.copy(id = 6L + i) } else emptyList()
        if (seed) {
            store.save(profile, goal, LocalDate.parse(day))
            weights.insert(weight)
            listOf(juice, recipe).forEach { diary.insertFood(it) }
            diary.insert(entry)
            history.forEach { diary.insert(it) }
            codes.forEach { diary.insertBarcode(FoodBarcode(it, juice.id)) }
            recipes.replaceComposition(recipe.id, 180.0, listOf(RecipeIngredient(juice, 180.0)))
            assertEquals(8, updates.download(requireNotNull(updates.check())))
            keys.forEach { favorites.setPinned(it, true) }
        }
        assertEquals(ProfileState(profile, listOf(DatedGoal(LocalDate.parse(day), goal))), store.load())
        assertEquals(listOf(weight), weights.observeAll().first())
        assertEquals(listOf(entry) + history.filter { it.date == day }, diary.observeDay(day).first().sortedBy { it.id })
        if (migration075) {
            assertEquals(listOf(entry) + history, diary.entriesBetween("2026-12-18", day).sortedBy { it.id })
            codes.forEach { assertEquals(juice, diary.lookupCode(it, StarterCatalog.alternateBarcode(it))) }
        }
        assertEquals(listOf(juice, recipe) + shared, diary.observeFoods().first().sortedBy { it.id })
        codes.forEach { assertEquals(juice, diary.findByBarcode(it)) }
        assertEquals(RecipeRecord(recipe.id, 180.0), recipes.observeRecipe(recipe.id).first())
        val part = recipes.observeIngredients(recipe.id).first().single()
        assertEquals(RecipeIngredientRecord(part.id, recipe.id, juice.id, juice.name, juice.unit,
            45.0, 0.5, 0.0, 10.75, 180.0), part)
        assertEquals(keys, favorites.observeKeys().first())
        assertEquals(shared, catalog.installed().sortedBy { it.id })
        assertEquals(snapshot.foods.map { it.id }.sorted(), catalog.proposalIds().sorted())
        assertEquals(2L, catalog.revision())
        assertEquals(CatalogInstallInfo(8, appliedAt), catalog.observeInstallInfo().first())
        check(updates.check() == null)
        assertEquals(CatalogInstallInfo(8, appliedAt), catalog.observeInstallInfo().first())
        check(!context.getSharedPreferences("catalog-updates", 0).contains("catalog-session"))
    }

    // Both versions run this test. Compare all shared fields except the explicitly
    // recalculated nutrition and the corrected translation of regular sour cream.
    private fun verifyBundledCatalog(seed: Boolean, migration078: Boolean, version: String) {
        val foods = StarterCatalog.load(context)
        val recipes = StarterCatalog.loadRegional(context, RegionalSource.NIAMNIAM_RECIPES)
        val olderCatalog = seed && !migration078
        assertEquals(if (olderCatalog) 166 else 1166, recipes.size)
        assertEquals(if (olderCatalog) 5655 else 6652, StarterCatalog.builtInCount(foods, listOf(recipes)))
        val replaced = foods.filter { it.source == FoodSource.PRODUCER_LABEL || it.source == FoodSource.USDA_SR28 }
        if (olderCatalog) {
            assertEquals(setOf("curd5", "cream20", "buckwheat"), replaced.map { it.sourceRecordId }.toSet())
        } else {
            assertEquals(FoodSource.USDA_SR28, replaced.single().source)
            assertEquals("20009", replaced.single().sourceRecordId)
        }
        val recalculated = setOf(
            "baked-syrniki", "fresh-shchi", "mushroom-soup", "vareniki-curd", "curd-bake",
            "skillet-syrniki", "cottage-herbs", "cottage-banana", "cottage-cherries", "cottage-dates",
            "creamy-potato-soup", "spinach-soup", "cauliflower-soup", "pumpkin-carrot", "cocoa-banana",
        )
        val original = if (migration078) foods + recipes.map { it.food }
            else (foods - replaced.toSet()) + recipes.take(166).map { it.food }
        assertEquals(if (migration078) 6653 else 5652, original.size)
        val translated = if (migration078) setOf("2708416", "2708536", "2709756", "2709819", "2709820", "2709821")
            else setOf("2705614")
        check(original.any { it.sourceRecordId == "bread-with-butter" })
        val bytes = original.sortedWith(compareBy({ it.source.name }, { it.sourceRecordId }))
            .joinToString("\n") { food ->
                val name = if (food.source == FoodSource.USDA_FNDDS && food.sourceRecordId in translated)
                    food.name.substringAfter(" / ") else food.name
                val fields = listOf(food.source.name, food.sourceRecordId, name, food.unit)
                val nutrients = if (!migration078 && food.source == FoodSource.NIAMNIAM_REFERENCE_RECIPE && food.sourceRecordId in recalculated)
                    emptyList() else listOf(food.caloriesPer100, food.proteinPer100, food.fatPer100, food.carbohydratePer100)
                (fields + nutrients).joinToString("\t")
            }.encodeToByteArray()
        val digest = Base64.getEncoder().encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(bytes))
        val prefs = context.getSharedPreferences("upgrade-test", 0)
        if (seed) check(prefs.edit().putString("original", digest).commit())
        assertEquals(prefs.getString("original", null), digest)
        InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply {
            putString("baseline", "version=$version cards=${original.size} sha256=$digest")
        })
    }
}
