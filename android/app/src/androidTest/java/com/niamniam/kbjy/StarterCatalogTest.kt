package com.niamniam.kbjy

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.niamniam.kbjy.data.FoodSource
import com.niamniam.kbjy.data.RegionalSource
import com.niamniam.kbjy.data.StarterCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StarterCatalogTest {
    @Test fun catalogCountDeduplicatesBySourceAndRecordIncludingRegionalRecipes() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val foods = StarterCatalog.load(context)
        val regional = RegionalSource.entries.map { StarterCatalog.loadRegional(context, it) }
        assertEquals(6652, StarterCatalog.builtInCount(foods, regional))
        assertEquals(6652, StarterCatalog.builtInCount(foods + foods.first(), regional + regional))
    }

    @Test fun onlyReplacedRiceIsHiddenWhileTheRecipeIsAvailable() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val foods = StarterCatalog.load(context)
        val rice = foods.single { it.source == FoodSource.USDA_FNDDS && it.sourceRecordId == "2709007" }
        val personal = rice.copy(source = FoodSource.LOCAL_MANUAL)
        val recipes = StarterCatalog.loadRegional(context, RegionalSource.NIAMNIAM_RECIPES)
        val current = StarterCatalog.currentFoods(foods + personal, listOf(recipes))
        assertEquals(foods.filterNot { it == rice } + personal, current)
        assertEquals(foods, StarterCatalog.currentFoods(foods, listOf(recipes.filterNot { it.id == "assembled-rice-vegetable" })))
        assertEquals(true, foods.contains(rice))
        val former = StarterCatalog.formerNames(foods)
        val replacement = recipes.single { it.id == "assembled-rice-vegetable" }.food
        for (english in listOf(false, true)) {
            val query = StarterCatalog.displayName(rice.name, english)
            val search = StarterCatalog.Search(query, former)
            assertEquals(replacement, search.regionalResults(recipes, true).first().food)
            assertEquals(0, search.rank(replacement))
            assertFalse(search.matches(replacement.copy(source = FoodSource.LOCAL_MANUAL)))
            val ranked = (current + replacement).filter { it.source != FoodSource.LOCAL_MANUAL && search.matches(it) }
                .sortedWith(search.order())
            assertEquals(replacement, ranked.first())
            assertEquals(1, ranked.count { it.sourceRecordId == "assembled-rice-vegetable" })
            assertFalse(rice in ranked)
        }
        assertFalse(StarterCatalog.Search("рис без добавления жира", former).matches(replacement))
        for (id in listOf("2709005", "2709006")) {
            assertTrue(current.any { it.source == FoodSource.USDA_FNDDS && it.sourceRecordId == id })
        }
        val salad = current.single { it.source == FoodSource.USDA_FNDDS && it.sourceRecordId == "2709819" }
        assertTrue(StarterCatalog.matches(salad.name, "салат огурцов"))
        assertTrue(StarterCatalog.matches(salad.name, "cucumber salad"))
    }

    @Test
    fun offlineSearchMeetsRussianAcceptanceThresholds() {
        val instrumentation = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val queries = instrumentation.context.assets.open("queries-ru.md").bufferedReader().useLines { lines ->
            lines.filter { it.substringBefore(". ").toIntOrNull() != null }.map { it.substringAfter(". ").trim() }.toList()
        }
        assertEquals(150, queries.size)
        val regional = RegionalSource.entries.flatMap { StarterCatalog.loadRegional(context, it) }
        val originals = StarterCatalog.load(context)
        val former = StarterCatalog.formerNames(originals)
        val cards = StarterCatalog.currentFoods(originals, listOf(regional)) + regional.map { it.food }
        assertEquals(6652, cards.size)
        assertTrue(cards.none { it.source == FoodSource.USDA_FNDDS && it.sourceRecordId == "2709007" })
        val dependencies = regional.associate { (it.food.source to it.food.sourceRecordId) to it.ingredientSources }
        val results = queries.map { query ->
            val search = StarterCatalog.Search(query, former)
            cards.filter { search.matches(it) }.sortedWith(search.order())
        }
        if (androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("catalogReport") == "true") {
            val sources = cards.map { it.source }.distinct()
            context.filesDir.resolve("catalog-results.tsv").bufferedWriter().use { writer ->
                results.forEachIndexed { index, hits ->
                    val required = if (hits.isEmpty()) emptyList() else sources.filter { source ->
                        hits.all { it.source == source || source in dependencies[it.source to it.sourceRecordId].orEmpty() }
                    }
                    val first = hits.firstOrNull()
                    writer.appendLine(listOf(queries[index], first?.let { StarterCatalog.displayName(it.name, false) } ?: "—",
                        first?.source?.name ?: "—", required.joinToString(",")).joinToString("\t"))
                }
            }
        }
        fun checkGroup(range: IntRange, threshold: Int) {
            val missing = range.filter { results[it].isEmpty() }.map { queries[it] }
            assertTrue("Missing: $missing", range.count() - missing.size >= threshold)
        }
        checkGroup(0..49, 45)
        checkGroup(50..149, 90)
    }

    @Test
    fun translatedSearchFindsTheRightFoodAndPreparationInBothLanguages() {
        val cards = StarterCatalog.load(ApplicationProvider.getApplicationContext())
            .filter { it.source == FoodSource.USDA_FNDDS }.associateBy { it.sourceRecordId }
        val translations = listOf(
            Triple("2705394", "Кефир", "Kefir"),
            Triple("2706164", "Свиные желудки", "Hog maws"),
            Triple("2706961", "Сэндвич с говядиной и сыром на пшеничном хлебе", "Cheese steak sandwich or sub on wheat"),
            Triple("2708993", "Красная фасоль с белым рисом", "Kidney beans and white rice"),
            Triple("2709331", "Сок чернослива 100%", "Prune juice, 100%"),
            Triple("2710185", "Льняное масло", "Flaxseed oil"),
            Triple("2705393", "Пахта", "Buttermilk"),
            Triple("2706204", "Маринованная колбаса", "Pickled sausage"),
            Triple("2706213", "Ливерная колбаса", "Liverwurst"),
            Triple("2706368", "Виноградные улитки (эскарго)", "Escargot"),
            Triple("2706501", "Говядина «Веллингтон»", "Beef wellington"),
            Triple("2707518", "Арахис сухой обжарки, слабосолёный", "Peanuts, dry roasted, lightly salted"),
            Triple("2707588", "Семена льна", "Flax seeds"),
            Triple("2707678", "Круассан", "Croissant"),
            Triple("2709181", "Лимонный сок 100%, свежевыжатый", "Lemon juice, 100%, freshly squeezed"),
            Triple("2709197", "Курага (абрикос сушёный)", "Apricot, dried"),
            Triple("2709234", "Питахайя (драконий фрукт)", "Dragon fruit"),
            Triple("2709282", "Малина замороженная", "Raspberries, frozen"),
            Triple("2709682", "Свекольный сок", "Beet juice"),
            Triple("2710184", "Хлопковое масло", "Cottonseed oil"),
            Triple("2710322", "Фруктовый лёд", "Freezer pop"),
        )
        for ((id, ru, en) in translations) {
            val card = cards.getValue(id)
            assertEquals(ru, StarterCatalog.displayName(card.name, false))
            assertEquals(en, StarterCatalog.displayName(card.name, true))
            assertTrue(ru, StarterCatalog.matches(card.name, ru))
            assertTrue(en, StarterCatalog.matches(card.name, en))
        }
    }

    @Test
    fun everyBundledCardHasBothLanguagesAndUniqueSourceKey() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val cards = StarterCatalog.load(context) +
            RegionalSource.entries.flatMap { StarterCatalog.loadRegional(context, it).map { row -> row.food } }
        assertEquals(cards.size, cards.distinctBy { it.source to it.sourceRecordId }.size)
        val sourceLabel = Regex("USDA|FNDDS|Open Food Facts", RegexOption.IGNORE_CASE)
        cards.forEach { food ->
            assertFalse(food.name, sourceLabel.containsMatchIn(food.name))
            val ru = StarterCatalog.displayName(food.name, false)
            val en = StarterCatalog.displayName(food.name, true)
            assertTrue(food.name, ru != en && ru.any { it in 'А'..'я' || it == 'ё' } && en.any { it in 'A'..'z' })
            assertFalse(food.name, ru.contains("&quot;") || en.contains("&quot;"))
        }
        assertTrue(cards.any { StarterCatalog.displayName(it.name, false) == "Рисовое молоко" &&
            StarterCatalog.displayName(it.name, true) == "Rice milk" })
        val translations = cards.associate { StarterCatalog.displayName(it.name, true) to StarterCatalog.displayName(it.name, false) }
        assertEquals("Соус дзадзики", translations["Tzatziki dip"])
        assertEquals("Индейка с подливкой", translations["Turkey with gravy"])
        assertEquals("Кукурузная лепёшка жареная", translations["Corn pone, fried"])
        for ((query, expected) in mapOf("молоко цельное" to "Молоко цельное", "рис" to "Рис белый варёный",
            "соль" to "Соль поваренная", "сахар" to "Сахар белый", "лапша из риса" to "Рисовая лапша")) {
            val search = StarterCatalog.Search(query)
            val first = cards.filter { search.matches(it.name) }.minBy { search.rank(it.name) }
            assertTrue(first.name, StarterCatalog.displayName(first.name, false).startsWith(expected))
        }
    }

    @Test
    fun bilingualBasicsAreInTheRegularSearchWithTheirSourceAndNutrition() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val basics = StarterCatalog.loadBasicFoods(context)
        val searchable = StarterCatalog.load(context)
        assertEquals(mapOf("vegetable" to 20, "fruit" to 40, "nut" to 15), basics.groupingBy { it.group }.eachCount())
        for ((_, food) in basics) {
            assertEquals(food, searchable.single { it.source == food.source && it.sourceRecordId == food.sourceRecordId })
            assertTrue(food.source in setOf(FoodSource.USDA_FNDDS, FoodSource.FNDDS_INGREDIENT))
            assertTrue(food.sourceRecordId!!.isNotBlank())
            assertEquals("g", food.unit)
            assertTrue(listOf(food.caloriesPer100, food.proteinPer100, food.fatPer100, food.carbohydratePer100)
                .all { it.isFinite() && it >= 0.0 })
            assertTrue(StarterCatalog.matches(food.name, StarterCatalog.displayName(food.name, false).substringBefore(' ')))
            assertTrue(StarterCatalog.matches(food.name, StarterCatalog.displayName(food.name, true).substringBefore(' ')))
        }
        val pumpkin = basics.single { it.food.sourceRecordId == "11422" }.food
        assertEquals(26.0, pumpkin.caloriesPer100, 0.0)
    }

    @Test
    fun knowsProvenanceOfBundledItemsAndCalculatedRecipeIngredients() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val removed = setOf("producer_labels.json", "off_names.json", "off_regional_sample.json", "usda_branded_sample.json",
            "usda_sr28_sample.json", "swedish_food_agency.json", "bls4_sample.json", "cofid_2021_sample.json")
        assertTrue(context.assets.list("")!!.none { it in removed })
        val allowed = setOf(FoodSource.USDA_FNDDS, FoodSource.FNDDS_INGREDIENT)
        assertTrue(StarterCatalog.load(context).all { it.source in allowed || it.source == FoodSource.USDA_SR28 })
        assertTrue(StarterCatalog.loadRegional(context, RegionalSource.NIAMNIAM_RECIPES).all {
            it.ingredientSources.isNotEmpty() && allowed.containsAll(it.ingredientSources)
        })
        for (source in RegionalSource.entries) {
            assertTrue(StarterCatalog.loadRegional(context, source).all {
                it.food.source == source.foodSource && it.food.sourceRecordId == it.id
            })
        }
        val risotto = StarterCatalog.loadRegional(context, RegionalSource.NIAMNIAM_RECIPES)
            .single { it.id == "mushroom-risotto" }
        assertEquals(setOf(FoodSource.USDA_FNDDS, FoodSource.FNDDS_INGREDIENT), risotto.ingredientSources)
    }

    @Test
    fun commonGroceriesAreVisibleAtTheStartInBothLanguages() {
        val foods = StarterCatalog.load(ApplicationProvider.getApplicationContext()).take(10)
        val common = listOf(
            "Соль" to "Salt", "Сахар" to "Sugar", "Хлеб" to "Bread",
            "Батон" to "Bread", "Молоко" to "Milk",
        )
        for ((russian, english) in common) {
            val item = foods.first { StarterCatalog.displayName(it.name, false).startsWith(russian) }
            assertTrue(StarterCatalog.displayName(item.name, true).startsWith(english))
        }
        assertEquals("Yogurt", StarterCatalog.displayName("Yogurt", false))
        assertEquals("Суп / салат", StarterCatalog.displayName("Суп / салат", true))
    }
    @Test
    fun bakedCabbagePieUsesNutritionPer100GramsOfTheFinishedPastry() {
        val recipes = StarterCatalog.loadRegional(
            ApplicationProvider.getApplicationContext(),
            RegionalSource.NIAMNIAM_RECIPES,
        )
        val pie = recipes.single { it.id == "baked-cabbage-pie" }
        assertTrue(pie.prepared)
        assertTrue(StarterCatalog.matches(pie.food.name, "пирожок печёный с капустой"))
        assertEquals("g", pie.food.unit)
        assertEquals(251.05, pie.food.caloriesPer100, 0.0)
        assertEquals(6.36, pie.food.proteinPer100, 0.0)
        assertEquals(7.36, pie.food.fatPer100, 0.0)
        assertEquals(40.15, pie.food.carbohydratePer100, 0.0)
    }

    @Test
    fun cherryVarenikiUsesNutritionPer100GramsAfterBoiling() {
        val recipes = StarterCatalog.loadRegional(
            ApplicationProvider.getApplicationContext(),
            RegionalSource.NIAMNIAM_RECIPES,
        )
        val vareniki = recipes.single { it.id == "cherry-vareniki" }
        assertTrue(vareniki.prepared)
        assertTrue(StarterCatalog.matches(vareniki.food.name, "вареники с вишней"))
        assertEquals("g", vareniki.food.unit)
        assertEquals(214.23, vareniki.food.caloriesPer100, 0.0)
        assertEquals(3.9, vareniki.food.proteinPer100, 0.0)
        assertEquals(4.87, vareniki.food.fatPer100, 0.0)
        assertEquals(38.69, vareniki.food.carbohydratePer100, 0.0)
    }

    @Test
    fun referenceRecipeNutritionUsesTheWeightOfTheAssembledDish() {
        val source = RegionalSource.entries.single { it.asset == "reference_recipes.json" }
        val recipes = StarterCatalog.loadRegional(ApplicationProvider.getApplicationContext(), source)
        val sandwich = recipes.single { it.id == "bread-with-butter" }
        assertTrue(sandwich.prepared)
        assertTrue(StarterCatalog.matches(sandwich.food.name, "бутерброд с маслом"))
        assertEquals("g", sandwich.food.unit)
        assertEquals(366.2, sandwich.food.caloriesPer100, 0.0)
        assertEquals(8.25, sandwich.food.proteinPer100, 0.0)
        assertEquals(19.19, sandwich.food.fatPer100, 0.0)
        assertEquals(40.25, sandwich.food.carbohydratePer100, 0.0)
    }

    @Test
    fun coldSoupNutritionIncludesTheWeightOfTheLiquidBase() {
        val source = RegionalSource.NIAMNIAM_RECIPES
        val recipes = StarterCatalog.loadRegional(ApplicationProvider.getApplicationContext(), source)
        val okroshka = recipes.single { it.id == "okroshka-kefir" }
        assertTrue(okroshka.prepared)
        assertTrue(StarterCatalog.matches(okroshka.food.name, "окрошка на кефире"))
        assertEquals("g", okroshka.food.unit)
        assertEquals(74.55, okroshka.food.caloriesPer100, 0.0)
        assertEquals(3.88, okroshka.food.proteinPer100, 0.0)
        assertEquals(3.28, okroshka.food.fatPer100, 0.0)
        assertEquals(7.59, okroshka.food.carbohydratePer100, 0.0)
    }

    @Test
    fun meatlessBorschtIsSearchableAsASeparatePreparedRecipe() {
        val source = RegionalSource.NIAMNIAM_RECIPES
        val recipes = StarterCatalog.loadRegional(ApplicationProvider.getApplicationContext(), source)
        val borscht = recipes.single { it.id == "lean-borscht" }
        assertTrue(borscht.prepared)
        assertTrue(StarterCatalog.matches(borscht.food.name, "борщ постный"))
        assertFalse(StarterCatalog.matches(borscht.food.name, "борщ с говядиной"))
        assertEquals("g", borscht.food.unit)
        assertEquals(42.96, borscht.food.caloriesPer100, 0.0)
        assertEquals(0.85, borscht.food.proteinPer100, 0.0)
        assertEquals(1.77, borscht.food.fatPer100, 0.0)
        assertEquals(6.23, borscht.food.carbohydratePer100, 0.0)
    }

    @Test
    fun mushroomRisottoUsesPreparedRiceAndCookedMushrooms() {
        val source = RegionalSource.NIAMNIAM_RECIPES
        val recipes = StarterCatalog.loadRegional(ApplicationProvider.getApplicationContext(), source)
        val risotto = recipes.single { it.id == "mushroom-risotto" }
        assertTrue(risotto.prepared)
        assertTrue(StarterCatalog.matches(risotto.food.name, "ризотто с грибами"))
        assertEquals(121.76, risotto.food.caloriesPer100, 0.0)
        assertEquals(3.44, risotto.food.proteinPer100, 0.0)
        assertEquals(3.66, risotto.food.fatPer100, 0.0)
        assertEquals(18.23, risotto.food.carbohydratePer100, 0.0)
    }

    @Test
    fun dairyRecipesUseTheGenericFoodsWithoutClaimingThePreviousFatPercentages() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val dairy = StarterCatalog.load(context).filter { it.source == FoodSource.USDA_FNDDS }
            .associateBy { it.sourceRecordId }
        assertFalse(StarterCatalog.matches(dairy.getValue("2705749").name, "Творог 5%"))
        assertFalse(StarterCatalog.matches(dairy.getValue("2705614").name, "Сметана 20%"))
        val recipes = StarterCatalog.loadRegional(context, RegionalSource.NIAMNIAM_RECIPES).associateBy { it.id }
        assertEquals(260.81, recipes.getValue("baked-syrniki").food.caloriesPer100, 0.0)
        assertEquals(33.42, recipes.getValue("fresh-shchi").food.caloriesPer100, 0.0)
    }

    @Test
    fun cookedBuckwheatRetainsTheSeparateCookedNutritionPer100Grams() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val cooked = StarterCatalog.load(context).single { StarterCatalog.matches(it.name, "гречка варёная") }
        val dry = StarterCatalog.load(context).single { StarterCatalog.matches(it.name, "гречка сухая") }
        assertFalse(StarterCatalog.matches(dry.name, "гречка варёная"))
        assertTrue(StarterCatalog.matches(dry.name, "dry buckwheat"))
        assertEquals(FoodSource.USDA_SR28, dry.source)
        assertEquals("20009", dry.sourceRecordId)
        assertEquals(346.0, dry.caloriesPer100, 0.0)
        assertEquals(11.73, dry.proteinPer100, 0.0)
        assertEquals(2.71, dry.fatPer100, 0.0)
        assertEquals(74.95, dry.carbohydratePer100, 0.0)
        assertEquals("g", cooked.unit)
        assertEquals(92.0, cooked.caloriesPer100, 0.0)
        assertEquals(3.38, cooked.proteinPer100, 0.0)
        assertEquals(0.62, cooked.fatPer100, 0.0)
        assertEquals(19.94, cooked.carbohydratePer100, 0.0)
    }
    @Test
    fun searchMatchesWordPrefixesWithoutMatchingTheMiddleOfAnotherWord() {
        assertFalse(StarterCatalog.matches("Гречка сухая", "уха"))
        assertTrue(StarterCatalog.matches("Уха из судака", "уха"))
        assertTrue(StarterCatalog.matches("Гречка сухая", "греч"))
        assertTrue(StarterCatalog.matches("Свёкла сырая", "свек сырая"))
        assertTrue(StarterCatalog.matches("Баклажан / Eggplant, raw", "egg raw"))
        assertTrue(StarterCatalog.matches("Хачапури по-аджарски", "по-адж"))
        assertFalse(StarterCatalog.matches("Сыр полутвёрдый", "сыр твёрдый"))
    }
    @Test
    fun newCalculatedDishesKeepDistinctFillingsAndValidPortions() {
        val recipes = StarterCatalog.loadRegional(ApplicationProvider.getApplicationContext(), RegionalSource.NIAMNIAM_RECIPES)
        assertTrue(recipes.size >= 56)
        val potato = recipes.single { StarterCatalog.matches(it.food.name, "вареники с картофелем") }
        val curd = recipes.single { StarterCatalog.matches(it.food.name, "вареники с творогом") }
        assertTrue(curd.food.proteinPer100 > potato.food.proteinPer100)
        assertTrue(recipes.all { it.prepared && it.food.caloriesPer100 > 0 && it.food.unit == "g" })
    }

    @Test
    fun readyDishesAreSearchableWithSourceNutritionAndWithoutInventedFillings() {
        val foods = StarterCatalog.load(ApplicationProvider.getApplicationContext())
        val dishes = foods.filter(StarterCatalog::isPreparedDish)
        assertEquals(88, dishes.size)
        for (query in listOf("картофель жареный", "оладьи", "яичница глазунья")) {
            assertTrue(query, dishes.any { StarterCatalog.matches(it.name, query) })
        }
        val chickenSkewer = dishes.single { StarterCatalog.matches(it.name, "шашлык из курицы") }
        assertEquals(104.0, chickenSkewer.caloriesPer100, 0.0)
        val meatballs = dishes.filter { StarterCatalog.matches(it.name, "тефтели с рисом") }
        assertEquals(2, meatballs.size)
        val tomatoMeatballs = meatballs.single { it.name.contains("томатном соусе") }
        assertEquals(153.0, tomatoMeatballs.caloriesPer100, 0.0)
        assertEquals(13.4, tomatoMeatballs.carbohydratePer100, 0.0)
        val rolls = dishes.single { StarterCatalog.matches(it.name, "голубцы с говядиной и рисом") }
        assertEquals(114.0, rolls.caloriesPer100, 0.0)
        assertTrue(StarterCatalog.matches(rolls.name, "голубцы с мясом и рисом"))
        assertTrue(dishes.any { StarterCatalog.matches(it.name, "борщ") })
        assertTrue(dishes.none { StarterCatalog.matches(it.name, "борщ постный") })
        assertTrue(dishes.none { StarterCatalog.matches(it.name, "вареники с картофелем") })
        val cucumberSalad = dishes.single { StarterCatalog.matches(it.name, "салат из огурцов и помидоров") }
        assertTrue(cucumberSalad.name.contains("с маслом и уксусом"))
        assertTrue(dishes.any { StarterCatalog.matches(it.name, "оладьи") })
        val drumsticks = dishes.filter { StarterCatalog.matches(it.name, "куриная голень запеченная") }
        assertEquals(2, drumsticks.size)
        assertTrue(drumsticks.any { it.name.contains("с кожей") && it.name.contains("skin eaten") })
        assertTrue(drumsticks.any { it.name.contains("без кожи") && it.name.contains("skin not eaten") })
        val bakedChicken = dishes.filter { StarterCatalog.matches(it.name, "курица запеченная") }
        assertEquals(2, bakedChicken.size)
        assertTrue(bakedChicken.any { it.name.contains("без кожи") && it.name.contains("skin not eaten") })
    }
    @Test
    fun regionalDishesPreserveSourceNamesAndPortionBasis() {
        val dishes = StarterCatalog.load(ApplicationProvider.getApplicationContext()).filter(StarterCatalog::isPreparedDish)
        val expected = mapOf(
            "суп гаспачо" to "Soup, gazpacho",
            "суп минестроне" to "Soup, minestrone",
            "суп рыбный буйабес" to "Soup, bouillabaisse",
            "суп луковый французский" to "Soup, French onion",
            "гренки французские" to "French toast, plain",
            "картофельный салат по-немецки" to "Potato salad, German style",
            "пирог с яблоками" to "Pie, apple",
            "сэндвич с курицей" to "Chicken fillet sandwich, grilled, on white bun",
            "котлета куриная" to "Chicken patty, breaded",
            "свинина тушёная" to "Stewed pork, Puerto Rican style",
            "шашлык из свинины" to "Pork shish kabob with vegetables, excluding potatoes",
            "суп сырный" to "Soup, broccoli cheese",
            "бутерброд с колбасой" to "Bologna sandwich on white",
            "суп с вермишелью" to "Soup, sopa de fideo aguada",
        )
        for ((query, sourceName) in expected) {
            val food = dishes.single { it.name.endsWith(" / $sourceName") }
            assertTrue(StarterCatalog.matches(food.name, query))
            assertEquals("g", food.unit)
        }
    }
    @Test
    fun commonFoodsAreDiscoverableInRussianWithoutChangingPreparation() {
        val foods = StarterCatalog.load(ApplicationProvider.getApplicationContext())
        val oatmeal = foods.filter { StarterCatalog.matches(it.name, "овсяная каша") }
        assertTrue(oatmeal.size > 2)
        assertTrue(oatmeal.any { it.name.contains("на воде") && it.name.contains("made with water") })
        assertTrue(oatmeal.any { it.name.contains("на молоке") && it.name.contains("made with milk") })
        assertTrue(foods.take(30).any { StarterCatalog.matches(it.name, "свекла сырая") })
    }
    @Test
    fun newRussianProduceNamesKeepTheOriginalFoodAndPreparation() {
        val foods = StarterCatalog.load(ApplicationProvider.getApplicationContext())
        val expected = mapOf(
            "лимон" to "2709168",
            "виноград" to "2709237",
            "капуста белокочанная" to "2709773",
            "цветная капуста" to "2709777",
            "баклажан" to "2709785",
            "перец сладкий зелёный" to "2709800",
            "перец сладкий красный" to "2709801",
            "фасоль варёная" to "2707349",
            "чечевица варёная" to "2707425",
            "сыр твёрдый" to "2705730",
        )
        for ((query, sourceId) in expected) {
            val food = foods.single { it.source == FoodSource.USDA_FNDDS && it.sourceRecordId == sourceId }
            assertTrue(StarterCatalog.matches(food.name, query))
            assertEquals("g", food.unit)
        }
    }
    @Test
    fun scannerCanLookUpSavedUpcAsEanAndViceVersa() {
        assertEquals("0797589001046", StarterCatalog.alternateBarcode("797589001046"))
        assertEquals("797589001046", StarterCatalog.alternateBarcode("0797589001046"))
        assertEquals(null, StarterCatalog.alternateBarcode("1234567890123"))
        assertEquals(null, StarterCatalog.alternateBarcode("product-link"))
    }
}
