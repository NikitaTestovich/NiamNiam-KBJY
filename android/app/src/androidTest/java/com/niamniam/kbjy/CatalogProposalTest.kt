package com.niamniam.kbjy

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.niamniam.kbjy.data.Food
import com.niamniam.kbjy.profile.RecipeIngredientRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList

class CatalogProposalTest {
    @get:Rule val compose = createComposeRule()

    @Test fun explainsWhySubmissionIsUnavailableWhenTheIntakeIsNotConfigured() {
        val food = Food(42, "Суп", "г", 60.0, 3.0, 2.0, 8.0)
        compose.setContent {
            CatalogProposalDialog(food, null, emptyList(), english = false, onDismiss = {}, endpoint = "")
        }

        compose.onNodeWithText("Отправка предложений не настроена для этой сборки.").assertExists()
        compose.onNodeWithText("Отправить").assertDoesNotExist()
        compose.onNodeWithText("Вернуться к карточке").assertIsEnabled()
    }

    @Test fun retryUsesTheSameProposalIdAndAcceptsADuplicateAcknowledgement() {
        val food = Food(42, "Суп", "г", 60.0, 3.0, 2.0, 8.0)
        val endpoint = "https://script.google.com/macros/s/test/exec"
        val attempts = CopyOnWriteArrayList<String>()
        compose.setContent {
            CatalogProposalDialog(food, null, emptyList(), english = false, onDismiss = {}, endpoint = endpoint,
                submit = { address, payload ->
                    assertEquals(endpoint, address)
                    assertEquals(food.name, payload.getString("name"))
                    val id = payload.getString("id")
                    attempts.add(id)
                    if (attempts.size == 1) JSONObject().put("error", "temporarily_unavailable")
                    else JSONObject().put("ok", true).put("id", id).put("duplicate", true)
                },
            )
        }

        compose.onNodeWithText("Отправить").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Не удалось отправить заявку. Проверьте интернет и повторите попытку.")
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Отправить").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Заявка отправлена на проверку.").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(2, attempts.size)
        assertEquals(attempts[0], attempts[1])
    }
    @Test fun recipePayloadContainsOnlyNutritionAndRecipeFields() {
        val food = Food(42, "Суп", "г", 60.0, 3.0, 2.0, 8.0, defaultPortion = 250.0)
        val ingredient = RecipeIngredientRecord(12, 42, 7, "Вода", "мл", 0.0, 0.0, 0.0, 0.0, 750.0)
        val payload = catalogProposal("test-id", food, 900.0, listOf(ingredient))
        assertEquals("recipe", payload.getString("source"))
        assertEquals(60.0, payload.getDouble("kcal"), 0.0)
        assertEquals(900.0, payload.getDouble("cookedGrams"), 0.0)
        assertEquals(setOf("id", "name", "unit", "kcal", "protein", "fat", "carbs", "source", "ingredients", "cookedGrams"),
            payload.keys().asSequence().toSet())
        val row = payload.getJSONArray("ingredients").getJSONObject(0)
        assertEquals(setOf("name", "amount", "unit"), row.keys().asSequence().toSet())
        assertEquals("ml", row.getString("unit"))
        assertFalse(payload.has("defaultPortion"))
    }
}
