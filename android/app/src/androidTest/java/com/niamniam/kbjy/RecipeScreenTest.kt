package com.niamniam.kbjy

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.niamniam.kbjy.data.DiaryDatabase
import com.niamniam.kbjy.data.Food
import com.niamniam.kbjy.profile.AppLanguage
import com.niamniam.kbjy.profile.ExistingRecipe
import com.niamniam.kbjy.profile.RecipeIngredient
import com.niamniam.kbjy.profile.RecipeScreen
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.Rule
import org.junit.Test

class RecipeScreenTest {
    private val compose = createComposeRule()
    private lateinit var db: DiaryDatabase
    private val database = object : ExternalResource() {
        private val queries = Executors.newSingleThreadExecutor()

        override fun before() {
            db = Room.inMemoryDatabaseBuilder(
                ApplicationProvider.getApplicationContext(), DiaryDatabase::class.java,
            ).setQueryExecutor(queries).build()
        }

        override fun after() {
            // The Compose rule has disposed the screen. Let in-flight Room reads finish before closing.
            try {
                queries.submit { db.close() }.get(10, TimeUnit.SECONDS)
            } finally {
                queries.shutdown()
            }
        }
    }

    @get:Rule val rules: RuleChain = RuleChain.outerRule(database).around(compose)

    @Test fun previousIngredientNameOpensOnlyTheCurrentRecipe() {
        val rice = Food(name = "Белый рис с морковью и горошком / White rice with carrots and peas",
            unit = "г", caloriesPer100 = 118.88, proteinPer100 = 2.5, fatPer100 = 3.0, carbohydratePer100 = 20.0,
            source = com.niamniam.kbjy.data.FoodSource.NIAMNIAM_REFERENCE_RECIPE,
            sourceRecordId = "assembled-rice-vegetable")
        compose.setContent {
            RecipeScreen(dao = db.diaryDao(), date = "2026-12-06", meal = "lunch", language = AppLanguage.RUSSIAN,
                onSaved = {}, onBack = {}, starterFoods = listOf(rice),
                formerNames = mapOf("assembled-rice-vegetable" to "Rice, white, with peas and carrots, fat added"),
                saveRecipe = { _, _, _, _ -> })
        }
        compose.onNodeWithText("Добавить ингредиент").performScrollTo().performClick()
        compose.onNodeWithText("Найти ингредиент").performTextInput("peas fat added")
        compose.onNodeWithText("Белый рис с морковью и горошком · г").performScrollTo().performClick()
        compose.onNodeWithText("Ингредиент: Белый рис с морковью и горошком").assertExists()
    }

    @Test
    fun previewRespectsTheExactYieldOfAnUntouchedSavedRecipe() {
        val ingredient = Food(name = "Рис", unit = "г", caloriesPer100 = 100.0,
            proteinPer100 = 0.0, fatPer100 = 0.0, carbohydratePer100 = 0.0)
        val recipe = ExistingRecipe(ingredient.copy(name = "Рецепт"), 1.004, listOf(RecipeIngredient(ingredient, 100.0)))
        compose.setContent {
            RecipeScreen(dao = db.diaryDao(), date = "2026-12-06", meal = "lunch", language = AppLanguage.RUSSIAN,
                initialRecipe = recipe, onSaved = {}, onBack = {}, saveRecipe = { _, _, _, _ -> })
        }
        compose.onNodeWithText("9960,16 ккал", substring = true).performScrollTo().assertExists()
    }

    @Test
    fun savesCatalogRecipeWithoutShowingOrRecordingAnEatenPortion() {
        var savedFood: Food? = null
        var savedEntry: com.niamniam.kbjy.data.DiaryEntry? = null
        val rice = Food(name = "Рис варёный", unit = "g", caloriesPer100 = 150.0,
            proteinPer100 = 3.0, fatPer100 = 1.0, carbohydratePer100 = 30.0)
        compose.setContent {
            RecipeScreen(
                dao = db.diaryDao(), date = "2026-11-21", meal = "lunch",
                language = AppLanguage.RUSSIAN, starterFoods = listOf(rice),
                allowDiaryEntry = false,
                onSaved = {}, onBack = {},
                saveRecipe = { food, _, _, entry -> savedFood = food; savedEntry = entry },
            )
        }
        compose.onNodeWithText("Название блюда").performTextInput("Рисовая тарелка")
        compose.onNodeWithText("Назад").performClick()
        compose.onNodeWithText("Редактировать дальше").performClick()
        compose.onNodeWithText("Рисовая тарелка").assertExists()
        compose.onNodeWithText("Добавить ингредиент").performScrollTo().performClick()
        compose.onNodeWithText("Найти ингредиент").performTextInput("рис")
        compose.onNodeWithText("Рис варёный · г").performClick()
        compose.onNodeWithText("Количество (г)").performTextInput("600")
        compose.onNodeWithText("Добавить ингредиент").performClick()
        compose.onNodeWithText("Вес готового блюда, г").performScrollTo().performTextInput("600")
        compose.onNodeWithText("Съеденная порция, г (необязательно)").assertDoesNotExist()
        compose.onNodeWithText("Сохранить рецепт").performClick()
        compose.waitUntil(10_000) { savedFood != null }
        assertEquals(150.0, savedFood!!.caloriesPer100, 0.001)
        assertNull(savedEntry)
    }
}
