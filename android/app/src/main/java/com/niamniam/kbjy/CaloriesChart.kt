package com.niamniam.kbjy

import android.app.DatePickerDialog
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.text.NumberFormat
import java.util.Locale

internal const val HISTORY_BAR_ALPHA = 0.8f

@Composable
internal fun CaloriesChart(
    today: LocalDate,
    period: CaloriesPeriod,
    calories: Map<LocalDate, Double>?,
    english: Boolean,
    highlightedDate: LocalDate? = null,
    onDaySelected: ((LocalDate) -> Unit)? = null,
    onPeriodChange: ((CaloriesPeriod) -> Unit)? = null,
) {
    val locale = if (english) Locale.ENGLISH else Locale.forLanguageTag("ru")
    val monthDayLabel = DateTimeFormatter.ofPattern(if (english) "M/d" else "d.MM", locale)
    val fullDate = DateTimeFormatter.ofPattern(if (english) "MMM d, yyyy" else "d MMM yyyy", locale)
    var choosePeriod by rememberSaveable { mutableStateOf(false) }
    var selectedDate by rememberSaveable(period.start.toString(), period.end.toString()) { mutableStateOf<String?>(null) }
    val selectedDay = highlightedDate ?: selectedDate?.let(LocalDate::parse)
    Card(Modifier.fillMaxWidth().testTag(if (highlightedDate == null) "today-calories-chart" else "history-calories-chart")) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = if (highlightedDate == null) 4.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(if (highlightedDate == null) 2.dp else 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (english) "Calories by day" else "Калории по дням",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                )
                if (highlightedDate != null) calories?.get(highlightedDate)?.let { value ->
                    val unit = if (english) "kcal" else "ккал"
                    Text("${formatDecimal(value, english)}\u00A0$unit",
                        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                }
                if (onPeriodChange != null) FilledTonalButton(onClick = { choosePeriod = true }) {
                    val defaultPeriod = period == CaloriesPeriod.lastWeek(today)
                    Text(if (defaultPeriod) {
                        if (english) "7 days" else "7 дней"
                    } else {
                        if (english) "Period" else "Период"
                    })
                    androidx.compose.material3.Icon(
                        androidx.compose.ui.res.painterResource(R.drawable.ic_nav_expand),
                        contentDescription = null,
                    )
                }
            }
            if (calories == null) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else if (calories.isEmpty() && highlightedDate == null) {
                Text(
                    if (english) "No meals logged for this period" else "За этот период нет записей о еде",
                    Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    textAlign = TextAlign.Center,
                )
            } else {
                val dates = remember(period) { period.dates() }
                val ticks = remember(calories) { calorieChartTicks(calories.values.maxOrNull() ?: 2000.0) }
                val tickNumber = remember(locale) {
                    NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 1 }
                }
                val labelHeight = with(LocalDensity.current) { MaterialTheme.typography.labelSmall.lineHeight.toDp() }
                val minimumColumn = 30.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
                val plotHeight = if (highlightedDate == null) 84.dp else 112.dp
                val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Column(
                        Modifier.height(plotHeight + labelHeight).testTag("calorie-chart-scale"),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.End,
                    ) {
                        for (tick in ticks.asReversed()) {
                            Box(Modifier.height(labelHeight), contentAlignment = Alignment.CenterEnd) {
                                Text(
                                    tickNumber.format(tick), style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                                )
                            }
                        }
                    }
                    BoxWithConstraints(Modifier.weight(1f)) {
                        val columnWidth = (maxWidth / minOf(dates.size, 7)).coerceAtLeast(minimumColumn)
                        Canvas(Modifier.fillMaxWidth().padding(top = labelHeight / 2).height(plotHeight)) {
                            for (index in ticks.indices) {
                                val y = size.height * index / ticks.lastIndex
                                drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                            }
                        }
                        val scroll = rememberLazyListState()
                        LaunchedEffect(period, highlightedDate) {
                            val index = dates.indexOf(highlightedDate)
                            scroll.scrollToItem(if (index >= 0) index else 0)
                        }
                        LazyRow(state = scroll, modifier = Modifier.testTag("calorie-days")) {
                            itemsIndexed(dates, key = { _, day -> day.toEpochDay() }) { index, day ->
                                val value = calories[day]
                                val isSelected = day == selectedDay
                                val valueLabel = value?.let { "${formatDecimal(it, english)} ${if (english) "kcal" else "ккал"}" }
                                    ?: if (english) "No entries" else "Нет записей"
                                Surface(
                                    onClick = {
                                        if (onDaySelected != null) onDaySelected(day) else selectedDate = day.toString()
                                    },
                                    modifier = Modifier.width(columnWidth).semantics {
                                        contentDescription = "${day.format(fullDate)} · $valueLabel"
                                        selected = isSelected
                                    },
                                    border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                        else MaterialTheme.colorScheme.surface.copy(alpha = 0f),
                                    contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                                        else MaterialTheme.colorScheme.onSurface,
                                    shape = MaterialTheme.shapes.small,
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Box(
                                            Modifier.padding(top = labelHeight / 2).height(plotHeight),
                                            contentAlignment = Alignment.BottomCenter,
                                        ) {
                                            if (value == null) {
                                                Text("—", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            } else {
                                                val ratio = (value / ticks.last()).coerceIn(0.0, 1.0).toFloat()
                                                Surface(
                                                    Modifier.width(22.dp).height((plotHeight * ratio).coerceAtLeast(3.dp)),
                                                    shape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp),
                                                    color = MaterialTheme.colorScheme.primary.copy(
                                                        alpha = if (highlightedDate == null || isSelected) 1f else HISTORY_BAR_ALPHA,
                                                    ),
                                                ) {}
                                            }
                                        }
                                        Spacer(Modifier.height(labelHeight / 2))
                                        val dateLabel = if (index == 0 || day.dayOfMonth == 1) day.format(monthDayLabel)
                                            else day.dayOfMonth.toString()
                                        Text(
                                            dateLabel,
                                            style = if (isSelected) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelSmall,
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (highlightedDate == null && (selectedDay != null || period != CaloriesPeriod.lastWeek(today))) {
                val detail = if (selectedDay == null) {
                    "${period.start.format(fullDate)} – ${period.end.format(fullDate)}"
                } else {
                    val value = calories?.get(selectedDay)
                    val amount = value?.let { "${formatDecimal(it, english)} ${if (english) "kcal" else "ккал"}" }
                        ?: if (english) "No entries" else "Нет записей"
                    "${selectedDay.format(fullDate)} · $amount"
                }
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (choosePeriod && onPeriodChange != null) {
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
    DiarySheet(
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
            DiaryAction(onClick = { onApply(period) }, enabled = period.isValid(today)) {
                Text(if (english) "Apply" else "Применить")
            }
        },
        dismissButton = { DiaryAction(secondary = true, onClick = onClose) { Text(if (english) "Cancel" else "Отмена") } },
    )
}
