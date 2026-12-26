package com.niamniam.kbjy

import android.os.Build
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
        check(mode in listOf("seed", "upgraded", "clean"))
        check(Build.MODEL.contains("sdk", ignoreCase = true))
        val id = if (mode == "clean") "clean073" else "accept073rev2"
        check(context.packageName == "com.niamniam.kbjy.$id")
        check(BuildConfig.VERSION_NAME == if (mode == "seed") "0.72" else "0.73")
        val store = ProfileStore(context)
        val db = DiaryDatabase.get(context)
        val diary = db.diaryDao()
        val catalog = db.downloadedCatalogDao()
        val recipes = db.recipeDao()
        val favorites = db.favoriteDao()
        val weights = WeightDatabase.get(context).weightDao()
        if (mode != "upgraded") {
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
        val keys = listOf(juice, recipe, shared.first()).map { requireNotNull(it.favoriteKey()) }
        if (mode == "seed") {
            store.save(profile, goal, LocalDate.parse(day))
            weights.insert(weight)
            listOf(juice, recipe).forEach { diary.insertFood(it) }
            diary.insert(entry)
            codes.forEach { diary.insertBarcode(FoodBarcode(it, juice.id)) }
            recipes.replaceComposition(recipe.id, 180.0, listOf(RecipeIngredient(juice, 180.0)))
            assertEquals(8, updates.download(requireNotNull(updates.check())))
            keys.forEach { favorites.setPinned(it, true) }
        }
        assertEquals(ProfileState(profile, listOf(DatedGoal(LocalDate.parse(day), goal))), store.load())
        assertEquals(listOf(weight), weights.observeAll().first())
        assertEquals(listOf(entry), diary.observeDay(day).first())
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
}
