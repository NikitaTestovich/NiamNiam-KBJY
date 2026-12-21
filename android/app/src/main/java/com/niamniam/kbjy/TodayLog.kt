package com.niamniam.kbjy

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.niamniam.kbjy.data.DiaryEntry
import com.niamniam.kbjy.data.StarterCatalog
import com.niamniam.kbjy.data.isWaterEntry
import com.niamniam.kbjy.data.mealId
import com.niamniam.kbjy.diary.DiaryEntryActions

internal fun drinkDetail(entry: DiaryEntry, english: Boolean): String {
    val amount = "${formatDecimal(entry.drinkMl, english)} ${displayUnit("ml", english)}"
    return if (entry.isWaterEntry()) amount else "$amount · ${mealName(entry.meal.mealId(), english)}"
}

@Composable
internal fun TodayLog(
    date: String, entries: List<DiaryEntry>, waterGoal: Double?, english: Boolean,
    onAddWater: () -> Unit, onMyFoods: () -> Unit, onAddMeal: (String) -> Unit,
    onEdit: (Long) -> Unit, onDelete: (Long) -> Unit,
) {
    var showDrinks by rememberSaveable(date) { mutableStateOf(false) }
    var openMeal by rememberSaveable(date) { mutableStateOf<String?>(null) }
    val drinks = entries.filter { it.drinkMl > 0 }
    val meals = entries.filterNot { it.isWaterEntry() }.groupBy { it.meal.mealId() }
    val kcal = if (english) "kcal" else "ккал"
    Column(Modifier.fillMaxWidth().testTag("today-water")) {
        FluidRiver(drinks.sumOf { it.drinkMl }, waterGoal, english, compact = true, onAddWater = onAddWater,
            onToggle = if (drinks.isEmpty()) null else ({ showDrinks = !showDrinks }), expanded = showDrinks)
        if (showDrinks) drinks.forEach { entry ->
            val amount = drinkDetail(entry, english)
            val name = if (entry.isWaterEntry()) (if (english) "Water" else "Вода")
                else StarterCatalog.displayName(entry.name, english)
            Row(Modifier.fillMaxWidth().testTag("today-water-entry-${entry.id}"), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.bodyMedium)
                    Text(amount, style = MaterialTheme.typography.bodySmall)
                }
                DiaryEntryActions(english, { onEdit(entry.id) }, { onDelete(entry.id) }, entryLabel = "$name, $amount")
            }
        }
    }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (english) "Meals" else "Приёмы пищи", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = onMyFoods) { Text(if (english) "My foods" else "Мои блюда") }
        }
        diaryMeals.forEach { type ->
            val rows = meals[type].orEmpty()
            val expanded = openMeal == type && rows.isNotEmpty()
            val addLabel = addToMealLabel(type, english)
            Column(Modifier.fillMaxWidth().testTag("today-meal-$type")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).heightIn(min = 52.dp)
                        .clickable(role = Role.Button, onClickLabel = if (rows.isEmpty()) addLabel else null) {
                            if (rows.isEmpty()) onAddMeal(type) else openMeal = if (expanded) null else type
                        }.semantics {
                            if (rows.isNotEmpty()) stateDescription = if (expanded)
                                (if (english) "Expanded" else "Развёрнуто") else (if (english) "Collapsed" else "Свёрнуто")
                        }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (rows.isNotEmpty()) Text(if (expanded) "▾" else "›", color = MaterialTheme.colorScheme.primary)
                        Text(mealName(type, english), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        if (rows.isNotEmpty()) Text("${formatDecimal(rows.sumOf { it.calories }, english)} $kcal",
                            style = MaterialTheme.typography.bodyMedium)
                    }
                    DiaryAddButton(addLabel, { onAddMeal(type) })
                }
                if (expanded) rows.forEach { entry ->
                    val name = StarterCatalog.displayName(entry.name, english)
                    val amount = "${formatDecimal(entry.amount, english)} ${displayUnit(entry.unit, english)}"
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(name)
                            Text("$amount · ${formatDecimal(entry.calories, english)} $kcal", style = MaterialTheme.typography.bodySmall)
                        }
                        DiaryEntryActions(english, { onEdit(entry.id) }, { onDelete(entry.id) },
                            entryLabel = "$name, $amount · ${mealName(type, english)}")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}
