package com.niamniam.kbjy.diary

import com.niamniam.kbjy.DiarySheet
import com.niamniam.kbjy.DiaryAction
import android.app.DatePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Card
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.niamniam.kbjy.data.DiaryEntry
import com.niamniam.kbjy.data.StarterCatalog
import com.niamniam.kbjy.data.isWaterEntry
import com.niamniam.kbjy.CaloriesChart
import com.niamniam.kbjy.CaloriesPeriod
import com.niamniam.kbjy.DEFAULT_WATER_GOAL_ML
import com.niamniam.kbjy.R
import com.niamniam.kbjy.formatDecimal
import com.niamniam.kbjy.profile.DailyGoal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun HistoryScreen(
    date: LocalDate,
    entries: List<DiaryEntry>,
    onDateSelected: (LocalDate) -> Unit,
    onDelete: suspend (Long) -> Unit,
    onAdd: (LocalDate) -> Unit,
    onUpdate: suspend (DiaryEntry) -> Unit,
    modifier: Modifier = Modifier,
    english: Boolean = false,
    chartCalories: Map<LocalDate, Double>? = emptyMap(),
    goal: DailyGoal? = null,
    onSetGoals: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingDelete by rememberSaveable { mutableStateOf<Long?>(null) }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf(false) }
    var expandWater by rememberSaveable(date.toString()) { mutableStateOf(false) }
    val dayEntries = entries.filter { it.date == date.toString() }
    val (waterEntries, mealEntries) = dayEntries.partition(DiaryEntry::isWaterEntry)
    val locale = if (english) Locale.ENGLISH else Locale.forLanguageTag("ru")
    fun number(value: Double) = "%.2f".format(locale, value)
    val formatter = DateTimeFormatter.ofPattern(if (english) "MMMM d, yyyy" else "d MMMM yyyy", locale)
    val listState = rememberLazyListState()
    LaunchedEffect(date) { listState.scrollToItem(0) }

    Column(modifier = modifier.fillMaxSize().padding(16.dp)) {
        Text(if (english) "History" else "История", style = MaterialTheme.typography.headlineSmall)
        Surface(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                HistoryDayButton(R.drawable.ic_nav_previous, if (english) "Previous day" else "День назад") { onDateSelected(date.minusDays(1)) }
                TextButton(
                    modifier = Modifier.weight(1f),
                    onClick = {
                        DatePickerDialog(
                            context,
                            { _, year, month, day -> onDateSelected(LocalDate.of(year, month + 1, day)) },
                            date.year,
                            date.monthValue - 1,
                            date.dayOfMonth,
                        ).show()
                    },
                ) { Text(date.format(formatter), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center) }
                HistoryDayButton(R.drawable.ic_nav_next, if (english) "Next day" else "День вперёд") { onDateSelected(date.plusDays(1)) }
            }
        }
        val grams = if (english) "g" else "г"
        val plannedWater = goal?.waterMl?.takeIf { it.isFinite() && it > 0.0 }
        LazyColumn(
            Modifier.weight(1f).testTag("history-list"),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                CaloriesChart(
                    today = date,
                    period = CaloriesPeriod.lastWeek(date),
                    calories = chartCalories,
                    english = english,
                    highlightedDate = date,
                    onDaySelected = onDateSelected,
                )
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (goal == null) (if (english) "Daily totals" else "Итоги дня")
                        else (if (english) "Day and goals" else "За день и по плану"),
                        Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    if (goal?.hasMacroGoals != true && onSetGoals != null) {
                        TextButton(onClick = onSetGoals) { Text(if (english) "Set goals" else "Настроить цели") }
                    }
                }
            }
            if (goal != null || chartCalories?.get(date) == null) item {
                HistoryMetric(if (english) "Calories" else "Калории", dayEntries.sumOf { it.calories }, goal?.calories,
                    if (english) "kcal" else "ккал", english)
            }
            item {
                val macros = listOf(
                    Triple(if (english) "Protein" else "Белки", dayEntries.sumOf { it.protein }, goal?.proteinTarget),
                    Triple(if (english) "Fat" else "Жиры", dayEntries.sumOf { it.fat }, goal?.fatTarget),
                    Triple(if (english) "Carbs" else "Углеводы", dayEntries.sumOf { it.carbohydrate }, goal?.carbohydrateTarget),
                )
                if (macros.all { it.third == null }) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        macros.forEach { (name, value, _) ->
                            Column(Modifier.weight(1f)) {
                                Text(name, style = MaterialTheme.typography.labelMedium)
                                Text(formatDecimal(value, english) + "\u00A0" + grams, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    macros.forEach { (name, value, target) -> HistoryMetric(name, value, target, grams, english) }
                }
            }
            item {
                HistoryMetric(if (english) "Fluid" else "Жидкость", dayEntries.sumOf { it.drinkMl },
                    plannedWater ?: DEFAULT_WATER_GOAL_ML, if (english) "ml" else "мл", english, usingDefault = plannedWater == null)
            }
            if (dayEntries.isNotEmpty()) {
                val sections = listOf("meals" to mealEntries, "water" to waterEntries)
                for ((key, sectionEntries) in sections) {
                    if (sectionEntries.isEmpty()) continue
                    if (key == "water" && sectionEntries.size > 1) {
                        item(key = "water-group") {
                            TextButton(onClick = { expandWater = !expandWater }, modifier = Modifier.fillMaxWidth().testTag("history-water-toggle")) {
                                val title = if (english) "Water entries" else "Записи воды"
                                Text("$title (${sectionEntries.size}) " + if (expandWater) "▾" else "›")
                            }
                        }
                        if (!expandWater) continue
                    }
                    items(sectionEntries, key = { it.id }) { entry ->
                        HistoryEntryCard(entry, english, ::number, onEdit = { editingId = entry.id },
                            onDelete = { pendingDelete = entry.id })
                    }
                }
            }
        }
        DiaryAction(onClick = { onAdd(date) }) {
            val shortDate = date.format(DateTimeFormatter.ofPattern(if (english) "MMM d" else "d MMMM", locale))
            Text(if (dayEntries.isEmpty()) (if (english) "Add for $shortDate" else "Добавить за $shortDate")
                else if (english) "Add entry" else "Добавить запись")
        }
    }
    dayEntries.find { it.id == editingId }?.let { entry ->
        DiaryEntryEditor(entry, english, onDismiss = { editingId = null }, onUpdate = onUpdate)
    }
    pendingDelete?.let { id ->
        DiarySheet(
            busy = busy,
            onDismissRequest = { if (!busy) { pendingDelete = null; error = false } },
            title = { Text(if (english) "Delete entry?" else "Удалить запись?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    dayEntries.firstOrNull { it.id == pendingDelete }?.let {
                        Text(StarterCatalog.displayName(it.name, english))
                    }
                    if (error) Text(if (english) "Could not delete. Try again." else "Не удалось удалить. Попробуйте ещё раз.")
                }
            },
            confirmButton = {
                DiaryAction(destructive = true, enabled = !busy, onClick = {
                    busy = true
                    error = false
                    scope.launch {
                        try {
                            onDelete(id)
                            pendingDelete = null
                        } catch (exception: CancellationException) {
                            throw exception
                        } catch (_: Exception) {
                            error = true
                        } finally {
                            busy = false
                        }
                    }
                }) {
                    Text(if (english) "Delete" else "Удалить")
                }
            },
            dismissButton = {
                DiaryAction(secondary = true, enabled = !busy, onClick = { pendingDelete = null; error = false }) {
                    Text(if (english) "Cancel" else "Отмена")
                }
            },
        )
    }
}

@Composable
private fun HistoryEntryCard(
    entry: DiaryEntry,
    english: Boolean,
    number: (Double) -> String,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        if (entry.isWaterEntry()) {
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    if (english) "Water · ${number(entry.drinkMl)} ml" else "Вода · ${number(entry.drinkMl)} мл",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                )
                DiaryEntryActions(english, onEdit, onDelete, entryLabel = (if (english) "Water " else "Вода ") + number(entry.drinkMl) + if (english) " ml" else " мл")
            }
        } else {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(StarterCatalog.displayName(entry.name, english), style = MaterialTheme.typography.titleMedium)
                val meal = when (entry.meal) {
                    "breakfast" -> if (english) "Breakfast" else "Завтрак"
                    "lunch", "Обед" -> if (english) "Lunch" else "Обед"
                    "dinner" -> if (english) "Dinner" else "Ужин"
                    "snack" -> if (english) "Snack" else "Перекус"
                    else -> entry.meal
                }
                val unit = when (entry.unit) {
                    "г", "g" -> if (english) "g" else "г"
                    "мл", "ml" -> if (english) "ml" else "мл"
                    else -> entry.unit
                }
                val calorieUnit = if (english) "kcal" else "ккал"
                Text("$meal · ${number(entry.amount)} $unit · ${number(entry.calories)} $calorieUnit")
                Text(
                    if (english) "P ${number(entry.protein)} g · F ${number(entry.fat)} g · C ${number(entry.carbohydrate)} g"
                    else "Б ${number(entry.protein)} г · Ж ${number(entry.fat)} г · У ${number(entry.carbohydrate)} г"
                )
                if (entry.drinkMl > 0) {
                    Text(if (english) "Fluid: ${number(entry.drinkMl)} ml" else "Жидкость: ${number(entry.drinkMl)} мл")
                }
                DiaryEntryActions(english, onEdit, onDelete, Modifier.fillMaxWidth(), StarterCatalog.displayName(entry.name, english) + ", " + number(entry.amount) + " " + unit + " · " + meal)
            }
        }
    }
}

@Composable
private fun HistoryDayButton(icon: Int, label: String, onClick: () -> Unit) {
    IconButton(onClick, modifier = Modifier.semantics { contentDescription = label }) {
        Icon(painterResource(icon), contentDescription = null)
    }
}

@Composable
private fun HistoryMetric(label: String, actual: Double, goal: Double?, unit: String, english: Boolean, usingDefault: Boolean = false) {
    val difference = goal?.minus(actual)
    val gap = difference?.let { formatDecimal(abs(it), english) }
    val excess = difference != null && difference < 0.0 && gap != "0"
    val color = if (excess) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val result = when {
        difference == null -> "—"
        gap == "0" -> if (english) "Goal reached" else "Цель достигнута"
        excess -> if (english) "$gap\u00A0$unit over goal" else "Выше цели на $gap\u00A0$unit"
        else -> if (english) "$gap\u00A0$unit left" else "Осталось $gap\u00A0$unit"
    }
    val amount = formatDecimal(actual, english)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, Modifier.weight(0.82f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(
                if (goal == null) "$amount\u00A0$unit" else "$amount / ${formatDecimal(goal, english)}\u00A0$unit",
                Modifier.weight(1.15f),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (goal != null) Text(
                result,
                Modifier.weight(1.1f),
                style = MaterialTheme.typography.bodySmall,
                color = color,
            )
        }
        if (goal != null) {
            val progress = if (gap == "0" || goal <= 0.0) 1f else (actual / goal).coerceIn(0.0, 1.0).toFloat()
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(6.dp),
                color = color,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                gapSize = 0.dp,
                drawStopIndicator = {},
            )
        }
        if (usingDefault) {
            Text(
                if (english) "Default target" else "Норма по умолчанию",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
