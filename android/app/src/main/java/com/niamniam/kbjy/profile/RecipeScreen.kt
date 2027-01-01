package com.niamniam.kbjy.profile

import com.niamniam.kbjy.formatDecimal
import com.niamniam.kbjy.displayUnit

import com.niamniam.kbjy.BackButton

import androidx.activity.compose.BackHandler
import com.niamniam.kbjy.DiarySheet
import com.niamniam.kbjy.DiaryAction
import com.niamniam.kbjy.DiaryField
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.niamniam.kbjy.PortionCalculator
import com.niamniam.kbjy.data.DiaryDao
import com.niamniam.kbjy.data.DiaryEntry
import com.niamniam.kbjy.data.Food
import com.niamniam.kbjy.data.FoodSource
import com.niamniam.kbjy.data.StarterCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class RecipeIngredient(val food: Food, val amount: Double)
data class ExistingRecipe(val food: Food, val cookedWeight: Double, val ingredients: List<RecipeIngredient>)

private val ingredientsSaver = Saver<List<RecipeIngredient>, String>(
    save = { ingredients ->
        JSONArray().apply {
            ingredients.forEach { ingredient ->
                val food = ingredient.food
                put(JSONObject().put("id", food.id).put("name", food.name).put("unit", food.unit)
                    .put("calories", food.caloriesPer100).put("protein", food.proteinPer100)
                    .put("fat", food.fatPer100).put("carbohydrate", food.carbohydratePer100)
                    .put("amount", ingredient.amount))
            }
        }.toString()
    },
    restore = { saved ->
        val array = JSONArray(saved)
        (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            RecipeIngredient(
                Food(id = item.getLong("id"), name = item.getString("name"), unit = item.getString("unit"),
                    caloriesPer100 = item.getDouble("calories"), proteinPer100 = item.getDouble("protein"),
                    fatPer100 = item.getDouble("fat"), carbohydratePer100 = item.getDouble("carbohydrate")),
                item.getDouble("amount"),
            )
        }
    },
)

fun calculateRecipe(name: String, ingredients: List<RecipeIngredient>, cookedWeight: Double): Food {
    require(name.isNotBlank() && ingredients.isNotEmpty() && cookedWeight.isFinite() && cookedWeight > 0)
    fun total(value: (Food) -> Double): Double = ingredients.sumOf {
        PortionCalculator.scale(value(it.food), it.amount)
    }
    return Food(
        name = name.trim(),
        unit = "g",
        caloriesPer100 = PortionCalculator.perHundred(total { it.caloriesPer100 }, cookedWeight),
        proteinPer100 = PortionCalculator.perHundred(total { it.proteinPer100 }, cookedWeight),
        fatPer100 = PortionCalculator.perHundred(total { it.fatPer100 }, cookedWeight),
        carbohydratePer100 = PortionCalculator.perHundred(total { it.carbohydratePer100 }, cookedWeight),
        source = FoodSource.LOCAL_RECIPE,
    )
}

@Composable
fun RecipeScreen(
    dao: DiaryDao,
    date: String,
    meal: String,
    language: AppLanguage,
    onSaved: () -> Unit,
    onBack: () -> Unit,
    initialRecipe: ExistingRecipe? = null,
    starterFoods: List<Food> = emptyList(),
    formerNames: Map<String, String> = emptyMap(),
    allowDiaryEntry: Boolean = true,
    onDelete: (() -> Unit)? = null,
    saveRecipe: suspend (Food, Double, List<RecipeIngredient>, DiaryEntry?) -> Unit,
) {
    val foods by dao.observeFoods().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val russian = language == AppLanguage.RUSSIAN
    fun label(ru: String, en: String) = if (russian) ru else en
    fun parseNumber(value: String) = value.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }
    var name by rememberSaveable(initialRecipe?.food?.id) { mutableStateOf(initialRecipe?.food?.name.orEmpty()) }
    var findingIngredient by rememberSaveable { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf("") }
    var selection by rememberSaveable(stateSaver = ingredientsSaver) { mutableStateOf<List<RecipeIngredient>>(emptyList()) }
    val selected = selection.firstOrNull()?.food
    var ingredientAmount by rememberSaveable { mutableStateOf("") }
    var ingredients by rememberSaveable(initialRecipe?.food?.id, stateSaver = ingredientsSaver) { mutableStateOf(initialRecipe?.ingredients.orEmpty()) }
    val originalCookedWeight = initialRecipe?.cookedWeight
    val displayCookedWeight = originalCookedWeight?.let { formatDecimal(it, !russian) }.orEmpty()
    var cookedWeight by rememberSaveable(initialRecipe?.food?.id) { mutableStateOf(displayCookedWeight) }
    var portion by rememberSaveable { mutableStateOf("") }
    val showServing = allowDiaryEntry && initialRecipe == null
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var discard by rememberSaveable { mutableStateOf(false) }
    val dirty = name != initialRecipe?.food?.name.orEmpty() || cookedWeight != displayCookedWeight ||
        ingredients != initialRecipe?.ingredients.orEmpty() || portion.isNotEmpty() || ingredientAmount.isNotEmpty()
    val requestBack: () -> Unit = {
        if (!saving) {
            if (dirty) discard = true else onBack()
        }
    }
    BackHandler(enabled = !discard, onBack = requestBack)
    if (discard) {
        DiarySheet(
            onDismissRequest = { discard = false },
            title = { Text(label("Выйти без сохранения?", "Discard your changes?")) },
            confirmButton = { DiaryAction(destructive = true, onClick = { discard = false; onBack() }) {
                Text(label("Выйти без сохранения", "Leave without saving"))
            } },
            dismissButton = { DiaryAction(secondary = true, onClick = { discard = false }) {
                Text(label("Редактировать дальше", "Keep editing"))
            } },
        )
    }
    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BackButton(english = !russian, enabled = !saving, onClick = requestBack)
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(if (initialRecipe == null) label("Создать рецепт", "Create recipe") else label("Изменить рецепт", "Edit recipe"),
                    Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                onDelete?.let { com.niamniam.kbjy.DeleteSavedFoodButton(!russian, it, enabled = !saving) }
            }
            DiaryField(name, { name = it }, label = label("Название блюда", "Recipe name"), modifier = Modifier.fillMaxWidth())
            Text(label("Ингредиенты", "Ingredients"), style = MaterialTheme.typography.titleMedium)
            if (!findingIngredient) DiaryAction(onClick = { findingIngredient = true }, secondary = true) {
                Text(label("Добавить ингредиент", "Add ingredient"))
            }
            if (findingIngredient) {
                DiaryField(search, { search = it }, label = label("Найти ингредиент", "Find an ingredient"), modifier = Modifier.fillMaxWidth())
                val results = remember(search, foods, starterFoods, formerNames) {
                    if (search.isBlank()) emptyList() else {
                        val query = StarterCatalog.Search(search, formerNames)
                        StarterCatalog.uniqueResults((foods + starterFoods).filter { query.matches(it) })
                            .sortedWith(query.order()).take(12)
                    }
                }
                results.forEach { food ->
                    OutlinedButton(onClick = { selection = listOf(RecipeIngredient(food, 0.0)) }) {
                        Text("${StarterCatalog.displayName(food.name, !russian)} · ${displayUnit(food.unit, !russian)}")
                    }
                }
                selected?.let { food ->
                    Text(label("Ингредиент: ", "Ingredient: ") + StarterCatalog.displayName(food.name, !russian))
                    DiaryField(
                        ingredientAmount, { ingredientAmount = it },
                        label = label("Количество", "Amount") + " (${displayUnit(food.unit, !russian)})",
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    OutlinedButton(onClick = {
                        val amount = parseNumber(ingredientAmount)
                        if (amount == null) {
                            error = label("Введите количество ингредиента.", "Enter an ingredient amount.")
                        } else {
                            ingredients = ingredients + RecipeIngredient(food, amount)
                            ingredientAmount = ""
                            selection = emptyList()
                            search = ""
                            findingIngredient = false
                            error = null
                        }
                    }) { Text(label("Добавить ингредиент", "Add ingredient")) }
                }
            }
            ingredients.forEachIndexed { index, ingredient ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${StarterCatalog.displayName(ingredient.food.name, !russian)}: ${formatDecimal(ingredient.amount, !russian)} ${displayUnit(ingredient.food.unit, !russian)}", modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = { ingredients = ingredients.filterIndexed { i, _ -> i != index } }) {
                        Text(label("Удалить", "Remove"))
                    }
                }
            }
            Text(label("Выход блюда", "Cooked yield"), style = MaterialTheme.typography.titleMedium)
            DiaryField(cookedWeight, { cookedWeight = it }, label = label("Вес готового блюда, г", "Cooked weight, g"),
                modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            val resolvedWeight = if (cookedWeight == displayCookedWeight) originalCookedWeight else parseNumber(cookedWeight)
            val preview = resolvedWeight?.takeIf { name.isNotBlank() && ingredients.isNotEmpty() }?.let {
                runCatching { calculateRecipe(name, ingredients, it) }.getOrNull()
            }
            Text(label("КБЖУ на 100 г", "Nutrition per 100 g"), style = MaterialTheme.typography.titleMedium)
            if (preview == null) {
                Text(label("Добавьте ингредиенты и вес готового блюда.", "Add ingredients and the cooked weight."),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val kcal = formatDecimal(preview.caloriesPer100, !russian)
                val macros = listOf(preview.proteinPer100, preview.fatPer100, preview.carbohydratePer100)
                    .joinToString(" / ") { formatDecimal(it, !russian) }
                Text(label("$kcal ккал · Б / Ж / У: $macros г", "$kcal kcal · Protein / fat / carbs: $macros g"))
            }
            if (showServing) DiaryField(portion, { portion = it }, label = label("Съеденная порция, г (необязательно)", "Serving eaten, g (optional)"), modifier = Modifier.fillMaxWidth())
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
        DiaryAction(enabled = !saving, onClick = {
            val weight = if (cookedWeight == displayCookedWeight) originalCookedWeight else parseNumber(cookedWeight)
            val amount = parseNumber(portion)
            if (name.isBlank() || ingredients.isEmpty() || weight == null || (showServing && portion.isNotBlank() && amount == null)) {
                error = if (showServing) label("Проверьте название, ингредиенты, вес и порцию.", "Check the name, ingredients, cooked weight and serving.")
                    else label("Проверьте название, ингредиенты и вес готового блюда.", "Check the name, ingredients and cooked weight.")
            } else {
                val food = calculateRecipe(name, ingredients, weight).copy(
                    id = initialRecipe?.food?.id ?: 0,
                    defaultPortion = initialRecipe?.food?.defaultPortion,
                    defaultIsDrink = initialRecipe?.food?.defaultIsDrink ?: false,
                )
                val entry = amount?.takeIf { showServing }?.let { serving -> DiaryEntry(
                    date = date, meal = meal, name = food.name, amount = serving, unit = food.unit,
                    calories = PortionCalculator.scale(food.caloriesPer100, serving),
                    protein = PortionCalculator.scale(food.proteinPer100, serving),
                    fat = PortionCalculator.scale(food.fatPer100, serving),
                    carbohydrate = PortionCalculator.scale(food.carbohydratePer100, serving),
                ) }
                saving = true
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { saveRecipe(food, weight, ingredients, entry) }
                        onSaved()
                    } catch (exception: kotlinx.coroutines.CancellationException) {
                        throw exception
                    } catch (_: Exception) {
                        saving = false
                        error = label("Не удалось сохранить рецепт.", "Could not save the recipe.")
                    }
                }
            }
        }) { Text(if (showServing && portion.isNotBlank()) label("Сохранить и добавить в дневник", "Save and add to diary") else label("Сохранить рецепт", "Save recipe")) }
    }
}
