package com.niamniam.kbjy

import android.app.DatePickerDialog
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun CaloriesChart(
    today: LocalDate,
    period: CaloriesPeriod,
    calories: Map<LocalDate, Double>?,
    english: Boolean,
    onPeriodChange: (CaloriesPeriod) -> Unit,
) {
    val locale = if (english) Locale.ENGLISH else Locale.forLanguageTag("ru")
    val dayLabel = DateTimeFormatter.ofPattern("d MMM", locale)
    val fullDate = DateTimeFormatter.ofPattern(if (english) "MMM d, yyyy" else "d MMM yyyy", locale)
    var choosePeriod by rememberSaveable { mutableStateOf(false) }
    var selectedDate by rememberSaveable(period.start.toString(), period.end.toString()) { mutableStateOf<String?>(null) }
    Card(Modifier.fillMaxWidth().testTag("today-calories-chart")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (english) "Calories by day" else "Калории по дням",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                )
                FilledTonalButton(onClick = { choosePeriod = true }) {
                    val defaultPeriod = period == CaloriesPeriod.lastWeek(today)
                    Text(if (defaultPeriod) {
                        if (english) "7 days ▾" else "7 дней ▾"
                    } else {
                        if (english) "Period ▾" else "Период ▾"
                    })
                }
            }
            if (calories == null) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else if (calories.isEmpty()) {
                Text(
                    if (english) "No meals logged for this period" else "За этот период нет записей о еде",
                    Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    textAlign = TextAlign.Center,
                )
            } else {
                val ceiling = (calories.values.maxOrNull() ?: 0.0).coerceAtLeast(1.0)
                val dates = remember(period) { period.dates() }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val columnWidth = (maxWidth / minOf(dates.size, 7)).coerceAtLeast(40.dp)
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        for (day in dates) {
                            val value = calories[day]
                            val valueLabel = value?.let { "${formatDecimal(it, english)} ${if (english) "kcal" else "ккал"}" }
                                ?: if (english) "No entries" else "Нет записей"
                            Surface(
                                onClick = { selectedDate = day.toString() },
                                modifier = Modifier.width(columnWidth).semantics {
                                    contentDescription = "${day.format(fullDate)} · $valueLabel"
                                },
                                color = if (day.toString() == selectedDate) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surface.copy(alpha = 0f),
                                shape = MaterialTheme.shapes.small,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(Modifier.height(100.dp), contentAlignment = Alignment.BottomCenter) {
                                        if (value == null) {
                                            Text("—", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        } else {
                                            Surface(
                                                Modifier.width(22.dp).height((94.dp * (value / ceiling).toFloat()).coerceAtLeast(3.dp)),
                                                shape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp),
                                                color = MaterialTheme.colorScheme.primary,
                                            ) {}
                                        }
                                    }
                                    Text(day.format(dayLabel), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                                }
                            }
                        }
                    }
                }
            }
            val selected = selectedDate?.let(LocalDate::parse)
            val detail = if (selected == null) {
                "${period.start.format(fullDate)} – ${period.end.format(fullDate)}"
            } else {
                val value = calories?.get(selected)
                val amount = value?.let { "${formatDecimal(it, english)} ${if (english) "kcal" else "ккал"}" }
                    ?: if (english) "No entries" else "Нет записей"
                "${selected.format(fullDate)} · $amount"
            }
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (choosePeriod) {
        CaloriesPeriodDialog(period, today, english, fullDate, { choosePeriod = false }) {
            onPeriodChange(it)
            choosePeriod = false
        }
    }
}

@Composable
private fun CaloriesPeriodDialog(
    initial: CaloriesPeriod,
    today: LocalDate,
    english: Boolean,
    formatter: DateTimeFormatter,
    onClose: () -> Unit,
    onApply: (CaloriesPeriod) -> Unit,
) {
    val context = LocalContext.current
    var startText by rememberSaveable { mutableStateOf(initial.start.toString()) }
    var endText by rememberSaveable { mutableStateOf(initial.end.toString()) }
    val period = CaloriesPeriod(LocalDate.parse(startText), LocalDate.parse(endText))
    fun choose(date: LocalDate, selected: (LocalDate) -> Unit) {
        DatePickerDialog(context, { _, year, month, day -> selected(LocalDate.of(year, month + 1, day)) },
            date.year, date.monthValue - 1, date.dayOfMonth).apply {
            datePicker.maxDate = today.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            show()
        }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (english) "Calorie chart period" else "Период графика") },
        text = {
            Column {
                TextButton(onClick = { choose(period.start) { startText = it.toString() } }) {
                    Text("${if (english) "From" else "С"} ${period.start.format(formatter)}")
                }
                TextButton(onClick = { choose(period.end) { endText = it.toString() } }) {
                    Text("${if (english) "To" else "По"} ${period.end.format(formatter)}")
                }
                if (!period.isValid(today)) {
                    Text(
                        if (english) "Choose dates in order and within six months."
                        else "Проверьте порядок дат и выберите период до шести месяцев.",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                TextButton(onClick = { onApply(CaloriesPeriod.lastWeek(today)) }) {
                    Text(if (english) "Last 7 days" else "Последние 7 дней")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(period) }, enabled = period.isValid(today)) {
                Text(if (english) "Apply" else "Применить")
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(if (english) "Cancel" else "Отмена") } },
    )
}
