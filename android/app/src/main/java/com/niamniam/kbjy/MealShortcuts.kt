package com.niamniam.kbjy

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.niamniam.kbjy.data.DiaryDao
import com.niamniam.kbjy.data.DiaryEntry
import com.niamniam.kbjy.data.StarterCatalog
import com.niamniam.kbjy.data.isWaterEntry
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

// The DAO returns snapshots in ascending date and insertion order.
internal fun mealCandidates(rows: List<DiaryEntry>, date: String, meal: String, repeat: Boolean): List<DiaryEntry> {
    val food = rows.filterNot { it.isWaterEntry() }
    if (!repeat) return food.asReversed().distinctBy { it.name.trim().lowercase() to it.unit }.take(12)
    val previous = food.lastOrNull { it.date < date && it.meal == meal } ?: return emptyList()
    return food.filter { it.date == previous.date && it.meal == meal }
}

@Composable
internal fun MealShortcuts(
    dao: DiaryDao, date: String, meal: String, title: String, english: Boolean, onSaved: () -> Unit,
) {
    var repeat by rememberSaveable(date, meal) { mutableStateOf<Boolean?>(null) }
    val recent = if (english) "Recent" else "Недавние"
    val previous = if (english) "Repeat meal" else "Повторить приём"
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(onClick = { repeat = false }, modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 8.dp)) { Text(recent) }
        FilledTonalButton(onClick = { repeat = true }, modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 8.dp)) { Text(previous) }
    }
    val copying = repeat ?: return
    val day = LocalDate.parse(date)
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<DiaryEntry>?>(null) }
    var selected by rememberSaveable { mutableStateOf<LongArray?>(null) }
    var failed by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(date, meal, copying) {
        try {
            val rows = dao.entriesBetween(day.minusDays(30).toString(), date)
            val choices = mealCandidates(rows, date, meal, copying)
            items = choices
            if (selected == null) selected = if (copying) choices.map { it.id }.toLongArray() else longArrayOf()
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
    }
    val chosen = selected ?: longArrayOf()
    val entries = items.orEmpty().filter { it.id in chosen }
    val kcal = if (english) "kcal" else "ккал"
    DiarySheet(
        busy = saving,
        onDismissRequest = { repeat = null },
        title = { Text(if (copying) previous else recent) },
        text = {
            Text("$title · ${formatDiaryDate(day, english)}", style = MaterialTheme.typography.titleMedium)
            if (failed) Text(if (english) "Could not access the diary. Try again." else "Ошибка доступа к дневнику. Повторите попытку.",
                color = MaterialTheme.colorScheme.error)
            if (items == null && !failed) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (items?.isEmpty() == true) Text(if (english) "No matching entries in the last 30 days."
                else "За последние 30 дней подходящих записей нет.")
            if (copying) items?.firstOrNull()?.let {
                val source = formatDiaryDate(LocalDate.parse(it.date), english)
                Text(if (english) "From $source" else "Из дневника за $source")
            }
            items.orEmpty().forEach { row ->
                val checked = row.id in chosen
                Row(Modifier.fillMaxWidth().toggleable(checked, enabled = !saving, role = Role.Checkbox) {
                    selected = if (it) chosen + row.id else chosen.filterNot { id -> id == row.id }.toLongArray()
                }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked, onCheckedChange = null)
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(StarterCatalog.displayName(row.name, english))
                        Text("${formatDecimal(row.amount, english)} ${displayUnit(row.unit, english)} · ${formatDecimal(row.calories, english)} $kcal",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            DiaryAction(enabled = !saving && entries.isNotEmpty(), onClick = {
                if (saving) return@DiaryAction
                saving = true
                failed = false
                scope.launch {
                    try {
                        dao.insertEntries(entries.map { it.copy(id = 0, date = date, meal = meal) })
                        onSaved()
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { failed = true }
                    finally { saving = false }
                }
            }) {
                val action = if (english) "Add" else "Добавить"
                Text("$action (${entries.size}) · ${formatDecimal(entries.sumOf { it.calories }, english)} $kcal")
            }
        },
        dismissButton = {
            DiaryAction(enabled = !saving, secondary = true, onClick = { repeat = null }) {
                Text(if (english) "Cancel" else "Отмена")
            }
        },
    )
}
