package com.niamniam.kbjy

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.niamniam.kbjy.data.Food
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class MyFoodsScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun catalogItemShowsLocalizedNameWithoutDatabaseLabel() {
        val food = Food(0L, "Кефир / Kefir", "г", 43.0, 3.0, 1.0, 4.0,
            source = com.niamniam.kbjy.data.FoodSource.USDA_FNDDS, sourceRecordId = "2705394")
        var clicked = false
        compose.setContent {
            androidx.compose.foundation.layout.Column {
                CatalogItemLink(food, false) { clicked = true }
                CatalogItemLink(food, true) {}
            }
        }
        compose.onNodeWithText("Кефир").performClick()
        compose.onNodeWithText("Kefir").assertExists()
        compose.onNodeWithText("43 ккал на 100 г").assertExists()
        compose.onNodeWithText("43 kcal per 100 g").assertExists()
        compose.onNodeWithText("USDA", substring = true).assertDoesNotExist()
        compose.runOnIdle { assertEquals(true, clicked) }
    }

    @Test fun deletionAsksForConfirmationAndCancellingLeavesTheCard() {
        val soup = Food(1, "Домашний суп", "г", 56.0, 2.0, 3.0, 6.0)
        val selected = androidx.compose.runtime.mutableStateOf<Food?>(null)
        val foods = androidx.compose.runtime.mutableStateOf(listOf(soup))
        compose.setContent {
            MyFoodsScreen(foods.value, english = false, onBack = {}, onNewFood = {}, onNewRecipe = {},
                onSuggest = {}, onDelete = { selected.value = it })
            selected.value?.let {
                DeleteSavedFoodDialog(it, english = false, onDismiss = { selected.value = null },
                    delete = { foods.value = emptyList() }, onDeleted = { selected.value = null })
            }
        }

        compose.onNodeWithText(soup.name).performClick()
        compose.onNodeWithContentDescription("Удалить карточку").performScrollTo().performClick()
        compose.onNodeWithText("Удалить карточку?").assertExists()
        compose.onNodeWithText("Отмена").performClick()
        compose.onNodeWithText(soup.name).assertExists()
        compose.onNodeWithContentDescription("Удалить карточку").performClick()
        compose.onNodeWithText("Удалить").performClick()
        compose.onNodeWithText("Добавьте продукт с этикетки или соберите рецепт из ингредиентов.").assertExists()
    }

    @Test fun offersTheSavedCardForModerationWithoutEnteringAPortion() {
        val soup = Food(1, "Домашний суп", "г", 56.0, 2.0, 3.0, 6.0)
        var suggestion: Food? = null
        compose.setContent {
            MyFoodsScreen(listOf(soup), english = false, onBack = {}, onNewFood = {}, onNewRecipe = {},
                onSuggest = { suggestion = it })
        }

        compose.onNodeWithText("Предложить в каталог").assertDoesNotExist()
        compose.onNodeWithText("Домашний суп").performClick()
        compose.onNodeWithText("Предложить в каталог").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(soup, suggestion) }
        compose.onNodeWithText("Порций").assertDoesNotExist()
    }

    @Test fun findsSavedFoodAndShowsNutritionWithoutAPortionForm() {
        val soup = Food(1, "Домашний суп", "г", 56.0, 2.0, 3.0, 6.0)
        val rice = soup.copy(id = 2, name = "Рис")
        compose.setContent { MyFoodsScreen(listOf(soup, rice), english = false, onBack = {}, onNewFood = {}, onNewRecipe = {}, onSuggest = {}) }

        compose.onNodeWithText("Поиск").performTextInput("суп")
        compose.onNodeWithText("Рис").assertDoesNotExist()
        compose.onNodeWithText("Домашний суп").performClick()
        compose.onNodeWithText("Пищевая ценность на 100 г").assertExists()
        compose.onNodeWithText("Порций").assertDoesNotExist()
        compose.onNodeWithText("Добавить").assertDoesNotExist()
        compose.onNodeWithText("Назад").performClick()
        compose.onNodeWithText("Мои блюда").assertExists()
        compose.onNodeWithText("Рис").assertDoesNotExist()
    }

    @Test fun offersSeparateCreationActionsWithAnEmptyCatalog() {
        val actions = mutableListOf<String>()
        compose.setContent {
            MyFoodsScreen(emptyList(), english = false, onBack = {},
                onNewFood = { actions.add("food") }, onNewRecipe = { actions.add("recipe") }, onSuggest = {})
        }
        compose.onNodeWithText("Создать").performClick()
        compose.onNodeWithText("Новый рецепт").performClick()
        compose.runOnIdle { assertEquals(listOf("food", "recipe"), actions) }
    }

    @Test fun usesTheEditorForTheSelectedCardType() {
        val soup = Food(1, "Домашний суп", "г", 56.0, 2.0, 3.0, 6.0)
        val rice = soup.copy(id = 2, name = "Рис")
        var editedId: Long? = null
        var editedFood: Food? = null
        compose.setContent {
            MyFoodsScreen(listOf(soup, rice), english = false, onBack = {}, onNewFood = {}, onNewRecipe = {},
                recipeIds = setOf(soup.id), onEditRecipe = { editedId = it }, onEditFood = { editedFood = it }, onSuggest = {})
        }
        compose.onNodeWithText("Рис").performClick()
        compose.onNodeWithText("Изменить рецепт").assertDoesNotExist()
        compose.onNodeWithText("Изменить продукт").performClick()
        compose.runOnIdle { assertEquals(rice, editedFood) }
        compose.onNodeWithText("Назад").performClick()
        compose.onNodeWithText("Домашний суп").performClick()
        compose.onNodeWithText("Изменить продукт").assertDoesNotExist()
        compose.onNodeWithText("Изменить рецепт").performClick()
        compose.runOnIdle { assertEquals(soup.id, editedId) }
    }

    @Test fun filtersByTypeAndKeepsTheFilterWhenReturningFromACard() {
        val soup = Food(1, "Домашний суп", "г", 56.0, 2.0, 3.0, 6.0)
        val mix = soup.copy(id = 2, name = "Овощи для супа")
        val rice = soup.copy(id = 3, name = "Рис")
        compose.setContent {
            MyFoodsScreen(listOf(soup, mix, rice), english = false, onBack = {}, onNewFood = {}, onNewRecipe = {},
                recipeIds = setOf(soup.id), onSuggest = {})
        }
        compose.onNodeWithText("Поиск").performTextInput("суп")
        compose.onNodeWithText("Рецепты").performClick()
        compose.onNodeWithText("Овощи для супа").assertDoesNotExist()
        compose.onNodeWithText("Домашний суп").performClick()
        compose.onNodeWithText("Назад").performClick()
        compose.onNodeWithText("Овощи для супа").assertDoesNotExist()
        compose.onNodeWithText("Продукты").performClick()
        compose.onNodeWithText("Домашний суп").assertDoesNotExist()
        compose.onNodeWithText("Рис").assertDoesNotExist()
        compose.onNodeWithText("Овощи для супа").assertExists()
    }
}
