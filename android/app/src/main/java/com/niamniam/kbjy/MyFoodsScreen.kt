package com.niamniam.kbjy

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.Surface
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.niamniam.kbjy.data.Food
import com.niamniam.kbjy.data.FoodSource
import com.niamniam.kbjy.data.DiaryDatabase
import com.niamniam.kbjy.data.StarterCatalog
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class MyFoodsFilter(val russian: String, val english: String) {
    ALL("Все", "All"),
    PRODUCTS("Продукты", "Products"),
    RECIPES("Рецепты", "Recipes"),
}

@Composable
internal fun MyFoodsScreen(foods: List<Food>, english: Boolean, onBack: () -> Unit,
                           onNewFood: () -> Unit, onNewRecipe: () -> Unit,
                           recipeIds: Set<Long>? = emptySet(), onEditRecipe: (Long) -> Unit = {},
                           onEditFood: (Food) -> Unit = {}, onSuggest: (Food) -> Unit,
                           onDelete: ((Food) -> Unit)? = null,
                           favorites: FavoriteControls? = null,
                           database: DiaryDatabase? = null) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(MyFoodsFilter.ALL) }
    var selectedId by rememberSaveable { mutableStateOf<Long?>(null) }
    val listState = rememberLazyListState()
    val selected = foods.firstOrNull { it.id == selectedId }
    val goBack = { if (selected == null) onBack() else selectedId = null }
    BackHandler(onBack = goBack)

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BackButton(english, onClick = goBack)
        if (selected != null) {
            val isRecipe = recipeIds?.let { selected.id in it || selected.source == FoodSource.LOCAL_RECIPE }
            val editLabel = when (isRecipe) {
                true -> if (english) "Edit recipe" else "Изменить рецепт"
                false -> if (english) "Edit food" else "Изменить продукт"
                null -> null
            }
            FoodNutritionCard(selected, english, editLabel,
                barcodeDatabase = database.takeIf { isRecipe == false },
                onEdit = { if (isRecipe == true) onEditRecipe(selected.id) else onEditFood(selected) },
                onSuggest = { onSuggest(selected) },
                onDelete = onDelete?.let { delete -> { delete(selected) } },
            )
        } else {
            Text(if (english) "My foods" else "Мои блюда", style = MaterialTheme.typography.headlineLarge)
            if (foods.isEmpty()) {
                Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Text(if (english) "Save a food from its label or create a recipe from ingredients."
                        else "Добавьте продукт с этикетки или соберите рецепт из ингредиентов.",
                        modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onNewFood, modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.medium) {
                    Text(if (english) "Create" else "Создать")
                }
                OutlinedButton(onClick = onNewRecipe, modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.medium) {
                    Text(if (english) "New recipe" else "Новый рецепт")
                }
            }
            if (foods.isNotEmpty()) {
                DiaryField(query, { query = it }, if (english) "Search" else "Поиск")
                if (recipeIds != null) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MyFoodsFilter.entries.forEach { option ->
                            FilterChip(selected = filter == option, onClick = { filter = option },
                                label = { Text(if (english) option.english else option.russian) })
                        }
                    }
                }
                val matches = foods.filter { food ->
                    val matchesType = when (filter) {
                        MyFoodsFilter.ALL -> true
                        MyFoodsFilter.PRODUCTS -> recipeIds?.contains(food.id) == false
                        MyFoodsFilter.RECIPES -> recipeIds?.contains(food.id) == true
                    }
                    matchesType && StarterCatalog.matches(food.name, query)
                }
                LazyColumn(state = listState) {
                    if (matches.isEmpty()) item { Text(if (english) "No matches" else "Ничего не найдено") }
                    items(matches, key = { it.id }) { food ->
                        androidx.compose.material3.Surface(
                            onClick = { selectedId = food.id }, modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            androidx.compose.material3.ListItem(
                                headlineContent = { Text(StarterCatalog.displayName(food.name, english)) },
                                trailingContent = favorites?.let { { it.Star(food, english) } },
                                supportingContent = {
                                    val unit = displayUnit(food.unit, english)
                                    val calories = formatDecimal(food.caloriesPer100, english)
                                    Text(if (english) "$calories kcal per 100 $unit" else "$calories ккал на 100 $unit")
                                },
                                colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun FoodNutritionCard(food: Food, english: Boolean, editLabel: String? = null, onEdit: () -> Unit = {},
                              barcodeDatabase: DiaryDatabase? = null,
                              onSuggest: (() -> Unit)? = null, onDelete: (() -> Unit)? = null) {
    val formatter = NumberFormat.getNumberInstance(if (english) Locale.ENGLISH else Locale.forLanguageTag("ru"))
        .apply { maximumFractionDigits = 2 }
    val unit = displayUnit(food.unit, english)
    val grams = if (english) "g" else "г"
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(StarterCatalog.displayName(food.name, english), style = MaterialTheme.typography.headlineLarge)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(if (english) "Source" else "Источник", style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(food.source.label(english), style = MaterialTheme.typography.bodyLarge)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(if (english) "Unit" else "Единица", style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(unit, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
            item {
                Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (english) "Nutrition per 100 $unit" else "Пищевая ценность на 100 $unit")
                        val calories = formatter.format(food.caloriesPer100)
                        Text(if (english) "$calories kcal" else "$calories ккал", style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.primary)
                        listOf(
                            (if (english) "Protein" else "Белки") to food.proteinPer100,
                            (if (english) "Fat" else "Жиры") to food.fatPer100,
                            (if (english) "Carbohydrates" else "Углеводы") to food.carbohydratePer100,
                        ).forEach { (label, value) ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(label, Modifier.weight(1f))
                                Text("${formatter.format(value)} $grams", Modifier.weight(1f), textAlign = TextAlign.End)
                            }
                        }
                    }
                }
            }
            if (barcodeDatabase != null) item(key = "codes-${food.id}") {
                BarcodePanel(barcodeDatabase, food, english)
            }
            onSuggest?.let { suggest ->
                item { DiaryAction(onClick = suggest, secondary = true) { Text(catalogProposalLabel(english)) } }
            }
            onDelete?.let { delete -> item { DeleteSavedFoodButton(english, delete) } }
        }
        if (editLabel != null) DiaryAction(onClick = onEdit) { Text(editLabel) }
    }
}

@Composable
internal fun DeleteSavedFoodButton(english: Boolean, onClick: () -> Unit, enabled: Boolean = true) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(painterResource(R.drawable.ic_delete_weight),
            contentDescription = if (english) "Delete saved card" else "Удалить карточку",
            tint = MaterialTheme.colorScheme.error)
    }
}

@Composable
internal fun DeleteSavedFoodDialog(
    food: Food,
    english: Boolean,
    onDismiss: () -> Unit,
    delete: suspend (Long) -> Unit,
    onDeleted: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var busy by remember(food.id) { mutableStateOf(false) }
    var error by remember(food.id) { mutableStateOf(false) }
    DiarySheet(
        busy = busy,
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (english) "Delete saved card?" else "Удалить карточку?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(StarterCatalog.displayName(food.name, english))
                Text(if (english) "Entries already in your diary will be kept."
                    else "Записи, уже внесённые в дневник, сохранятся.")
                if (error) Text(if (english) "Could not delete the card. Try again."
                    else "Не удалось удалить карточку. Повторите попытку.", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            DiaryAction(destructive = true, enabled = !busy, onClick = {
                busy = true
                error = false
                scope.launch {
                    try {
                        delete(food.id)
                        onDeleted()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        error = true
                    } finally {
                        busy = false
                    }
                }
            }) { Text(if (english) "Delete" else "Удалить") }
        },
        dismissButton = { DiaryAction(secondary = true, enabled = !busy, onClick = onDismiss) { Text(if (english) "Cancel" else "Отмена") } },
    )
}
