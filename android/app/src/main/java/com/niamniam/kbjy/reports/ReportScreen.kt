package com.niamniam.kbjy.reports

import com.niamniam.kbjy.BackButton
import com.niamniam.kbjy.formatDiaryDate

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Alignment
import androidx.compose.material3.Text
import androidx.compose.material3.Surface
import androidx.compose.foundation.selection.selectableGroup
import com.niamniam.kbjy.DiaryAction
import com.niamniam.kbjy.DiaryChoice
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.niamniam.kbjy.data.DiaryDao
import com.niamniam.kbjy.profile.AppLanguage
import com.niamniam.kbjy.profile.ProfileStore
import com.niamniam.kbjy.profile.WeightDatabase
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

private enum class ReportPeriod { WEEK, MONTH, ALL }

@Composable
fun ReportScreen(dao: DiaryDao, language: AppLanguage, onBack: () -> Unit) {
    val english = language == AppLanguage.ENGLISH
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var period by rememberSaveable { mutableStateOf(ReportPeriod.WEEK) }
    var anchorText by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    val anchor = LocalDate.parse(anchorText)
    var selectedMask by rememberSaveable { mutableIntStateOf(7) }
    fun selection(mask: Int) = ReportSheet.entries.filter { mask and (1 shl it.ordinal) != 0 }.toSet()
    val sheets = selection(selectedMask)
    var pendingMask by rememberSaveable { mutableIntStateOf(0) }
    var pendingPeriod by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingAnchor by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var exportFailed by rememberSaveable { mutableStateOf(false) }
    var shareFailed by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<DailyReport?>(null) }
    var latestDate by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf(false) }
    var loadAttempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(period, anchor, dao, loadAttempt) {
        loading = true
        loadError = false
        report = null
        try {
            val loaded = withContext(Dispatchers.IO) { loadReport(dao, context, period, anchor) }
            latestDate = if (loaded.entries.isEmpty() && loaded.weights.isEmpty()) {
                val lastWeight = WeightDatabase.get(context).weightDao().observeAll().first().maxOfOrNull { it.date }
                listOfNotNull(dao.latestEntryDate(), lastWeight).maxOrNull()
            } else null
            report = loaded
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            loadError = true
        } finally {
            loading = false
        }
    }
    val save = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(XLSX_MIME_TYPE)
    ) { uri ->
        if (uri != null) {
            val requested = selection(pendingMask)
            val selectedPeriod = pendingPeriod?.let { runCatching { ReportPeriod.valueOf(it) }.getOrNull() }
            val selectedAnchor = pendingAnchor?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            pendingPeriod = null
            pendingAnchor = null
            busy = true
            message = null
            shareFailed = false
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val selectedReport = loadReport(dao, context, checkNotNull(selectedPeriod), checkNotNull(selectedAnchor))
                        val output = context.contentResolver.openOutputStream(uri)
                            ?: error("Could not open selected file")
                        output.use { XlsxExporter.write(selectedReport, it, english, requested) }
                    }
                    message = if (english) "Report saved" else "Отчёт сохранён"
                    exportFailed = false
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    exportFailed = true
                    message = if (english) "Could not save the XLSX file. Check free space and choose a writable folder."
                        else "Не удалось сохранить XLSX. Проверьте свободное место и выберите папку, в которую можно сохранить файл."
                } finally {
                    busy = false
                }
            }
        } else { pendingPeriod = null; pendingAnchor = null }
    }
    val bounds = periodBounds(period, anchor)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
        BackButton(english, enabled = !busy, onClick = onBack)
        Text(if (english) "Reports" else "Отчёты", style = MaterialTheme.typography.headlineMedium)
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()).selectableGroup(),
                ) {
                    ReportPeriod.entries.forEach { option ->
                        val label = when (option) {
                            ReportPeriod.WEEK -> if (english) "Week" else "Неделя"
                            ReportPeriod.MONTH -> if (english) "Month" else "Месяц"
                            ReportPeriod.ALL -> if (english) "All time" else "Всё время"
                        }
                        DiaryChoice(label, selected = period == option, enabled = !busy) { period = option }
                    }
                }
                if (period != ReportPeriod.ALL) {
                    Text("${formatDiaryDate(bounds.first, english)} – ${formatDiaryDate(bounds.second, english)}",
                        style = MaterialTheme.typography.titleMedium)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (offset in listOf(-1L, 1L)) {
                            val label = if (offset < 0) {
                                if (english) "Previous period" else "Предыдущий период"
                            } else if (english) "Next period" else "Следующий период"
                            OutlinedButton(
                                onClick = {
                                    anchorText = (if (period == ReportPeriod.WEEK) anchor.plusWeeks(offset)
                                        else anchor.plusMonths(offset)).toString()
                                },
                                modifier = Modifier.weight(1f),
                                enabled = !busy,
                                shape = MaterialTheme.shapes.medium,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            ) {
                                Text(label, textAlign = TextAlign.Center)
                            }
                        }
                    }
                } else {
                    Text(if (english) "All recorded dates" else "Все даты с записями")
                    report?.let { Text("${formatDiaryDate(it.from, english)} – ${formatDiaryDate(it.to, english)}") }
                }
            }
        }
        when {
            loading -> Text(if (english) "Loading…" else "Загрузка…")
            loadError -> {
                Text(if (english) "Could not read the diary." else "Не удалось прочитать дневник.", color = MaterialTheme.colorScheme.error)
                OutlinedButton(onClick = { loadAttempt++ }) { Text(if (english) "Retry loading" else "Повторить загрузку") }
            }
            report != null -> {
                val data = checkNotNull(report)
                if (data.entries.isEmpty() && data.weights.isEmpty()) {
                    Text(if (english) "No entries or measurements in this period. Choose another period."
                        else "За этот период нет записей и замеров. Выберите другой период.")
                    latestDate?.let { last ->
                        OutlinedButton(onClick = { anchorText = last }) {
                            Text(if (english) "Last period with data" else "К последнему периоду с записями")
                        }
                    }
                } else {
                    val summary = data.summary()
                    val total = data.days.size
                    Text(if (english) "Days with food: ${summary.calories.count}/$total · Drinks: ${summary.drinkMl.count}/$total"
                        else "Дни с едой: ${summary.calories.count}/$total · С напитками: ${summary.drinkMl.count}/$total")
                    ReportSummaryView(summary, english)
                    Text(if (english) "Sheets to include" else "Листы XLSX", style = MaterialTheme.typography.titleMedium)
                    ReportSheet.entries.forEach { sheet ->
                        val label = when (sheet) {
                            ReportSheet.DAYS -> if (english) "Daily totals" else "По дням"
                            ReportSheet.DIARY -> if (english) "Diary entries" else "Записи дневника"
                            ReportSheet.WEIGHT -> if (english) "Weight and daily weight column" else "Вес и столбец веса по дням"
                        }
                        Row(Modifier.fillMaxWidth().toggleable(sheet in sheets, enabled = !busy, role = Role.Checkbox) {
                            selectedMask = selectedMask xor (1 shl sheet.ordinal)
                        }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(sheet in sheets, onCheckedChange = null)
                            Text(label, Modifier.padding(start = 12.dp))
                        }
                    }
                    if (data.hasSelectedData(sheets)) {
                        val range = "${formatDiaryDate(data.from, english)} – ${formatDiaryDate(data.to, english)}"
                        Text(if (english) "Before sharing, check the selected sheets for personal data. $range"
                            else "Перед отправкой проверьте, хотите ли вы делиться данными выбранных листов. $range",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    if (!data.hasSelectedData(sheets)) Text(if (english) "Choose a sheet with data."
                        else "Выберите лист с данными.", color = MaterialTheme.colorScheme.error)
                }
            }
        }
        DiaryAction(
            onClick = {
                pendingMask = selectedMask
                pendingPeriod = period.name
                pendingAnchor = anchor.toString()
                save.launch("NiamNiam-${LocalDate.now()}.xlsx")
            },
            enabled = !busy && !loading && report?.hasSelectedData(sheets) == true,
        ) { Text(if (exportFailed) {
            if (english) "Retry saving" else "Повторить сохранение"
        } else if (english) "Save XLSX" else "Сохранить XLSX") }
        DiaryAction(
            secondary = true,
            onClick = {
                val selectedPeriod = period
                val selectedAnchor = anchor
                busy = true
                message = null
                shareFailed = false
                scope.launch {
                    try {
                        val chooser = withContext(Dispatchers.IO) {
                            val selectedReport = loadReport(dao, context, selectedPeriod, selectedAnchor)
                            reportShareIntent(context, selectedReport, english, sheets)
                        }
                        context.startActivity(chooser)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        shareFailed = true
                        message = if (english) "Could not share the XLSX file. Try again."
                        else "Не удалось поделиться XLSX. Попробуйте ещё раз."
                    } finally {
                        busy = false
                    }
                }
            },
            enabled = !busy && !loading && report?.hasSelectedData(sheets) == true,
        ) { Text(if (english) "Share XLSX" else "Поделиться XLSX") }
        message?.let {
            Text(it, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = if (exportFailed || shareFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun ReportSummaryView(summary: ReportSummary, english: Boolean) {
    fun format(value: Double) = com.niamniam.kbjy.formatDecimal(value, english)
    fun line(label: String, value: ReportAverage, unit: String): String {
        val actual = value.actual ?: return "$label: —"
        val goal = value.goal?.let {
            if (english) ", average goal ${format(it)} $unit (${value.goalDays} days)"
            else ", средняя цель ${format(it)} $unit (${value.goalDays} дн.)"
        }.orEmpty()
        return if (english) "$label: ${format(actual)} $unit (${value.count} days)$goal"
        else "$label: ${format(actual)} $unit (${value.count} дн.)$goal"
    }
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (english) "Daily averages" else "Среднее за день", style = MaterialTheme.typography.titleMedium)
            Text(line(if (english) "Calories" else "Калории", summary.calories, if (english) "kcal" else "ккал"))
            Text(line(if (english) "Protein" else "Белки", summary.protein, if (english) "g" else "г"))
            Text(line(if (english) "Fat" else "Жиры", summary.fat, if (english) "g" else "г"))
            Text(line(if (english) "Carbohydrate" else "Углеводы", summary.carbohydrate, if (english) "g" else "г"))
            Text(line(if (english) "Drinks" else "Жидкость", summary.drinkMl, if (english) "ml" else "мл"))
            val change = summary.weightChangeKg?.let { format(it) } ?: "—"
            Text(if (english) "Weight change: $change kg" else "Изменение веса: $change кг")
        }
    }
}

private suspend fun loadReport(
    dao: DiaryDao,
    context: android.content.Context,
    period: ReportPeriod,
    anchor: LocalDate,
): DailyReport {
    val bounds = periodBounds(period, anchor)
    val entries = dao.entriesBetween(bounds.first.toString(), bounds.second.toString())
    val weights = WeightDatabase.get(context).weightDao().observeAll().first()
    val goals = ProfileStore(context).load()?.goals.orEmpty()
    val dates = entries.map { LocalDate.parse(it.date) } + weights.map { LocalDate.parse(it.date) }
    val actualBounds = if (period == ReportPeriod.ALL && dates.isNotEmpty()) {
        dates.minOrNull()!! to dates.maxOrNull()!!
    } else if (period == ReportPeriod.ALL) {
        anchor to anchor
    } else bounds
    return DailyReports.create(actualBounds.first, actualBounds.second, entries, goals, weights)
}

private fun periodBounds(period: ReportPeriod, anchor: LocalDate): Pair<LocalDate, LocalDate> =
    when (period) {
        ReportPeriod.WEEK -> anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).let {
            it to it.plusDays(6)
        }
        ReportPeriod.MONTH -> anchor.withDayOfMonth(1).let {
            it to it.with(TemporalAdjusters.lastDayOfMonth())
        }
        ReportPeriod.ALL -> LocalDate.of(1, 1, 1) to LocalDate.of(9999, 12, 31)
    }
