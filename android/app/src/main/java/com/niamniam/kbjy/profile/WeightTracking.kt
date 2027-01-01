package com.niamniam.kbjy.profile

import com.niamniam.kbjy.DiarySheet
import com.niamniam.kbjy.DiaryField
import com.niamniam.kbjy.DiaryAction
import com.niamniam.kbjy.BackButton
import com.niamniam.kbjy.R
import com.niamniam.kbjy.formatDecimal
import com.niamniam.kbjy.formatDiaryDate

import android.app.DatePickerDialog
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit

@Entity(tableName = "weight_measurements")
data class WeightMeasurement(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,
    val kilograms: Double,
)

@Dao
interface WeightDao {
    @Query("SELECT * FROM weight_measurements ORDER BY date ASC, id ASC")
    fun observeAll(): Flow<List<WeightMeasurement>>

    @Insert suspend fun insert(measurement: WeightMeasurement)
    @Update suspend fun update(measurement: WeightMeasurement)
    @Query("DELETE FROM weight_measurements WHERE id = :id")
    suspend fun delete(id: Long)
}

@Database(entities = [WeightMeasurement::class], version = 1, exportSchema = false)
abstract class WeightDatabase : RoomDatabase() {
    abstract fun weightDao(): WeightDao

    companion object {
        @Volatile private var instance: WeightDatabase? = null
        fun get(context: Context): WeightDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, WeightDatabase::class.java, "weight.db")
                .build().also { instance = it }
        }
    }
}

enum class WeightPeriod { WEEK, MONTH, ALL }

fun weightsInPeriod(measurements: List<WeightMeasurement>, period: WeightPeriod, today: LocalDate): List<WeightMeasurement> {
    val firstDate = when (period) {
        WeightPeriod.WEEK -> today.with(java.time.DayOfWeek.MONDAY)
        WeightPeriod.MONTH -> today.withDayOfMonth(1)
        WeightPeriod.ALL -> LocalDate.MIN
    }
    return measurements.filter {
        val date = LocalDate.parse(it.date)
        !date.isBefore(firstDate) && !date.isAfter(today)
    }.sortedWith(compareBy<WeightMeasurement> { it.date }.thenBy { it.id })
}

@Composable
fun WeightScreen(dao: WeightDao, language: AppLanguage, profileWeight: Double? = null, onBack: () -> Unit) {
    val all by dao.observeAll().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var date by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var value by rememberSaveable { mutableStateOf("") }
    var editId by rememberSaveable { mutableStateOf<Long?>(null) }
    var formOpen by rememberSaveable { mutableStateOf(false) }
    var originalWeight by rememberSaveable { mutableStateOf<Double?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<Long?>(null) }
    var period by rememberSaveable { mutableStateOf(WeightPeriod.MONTH) }
    var error by rememberSaveable { mutableStateOf(false) }
    var storageError by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val isRussian = language == AppLanguage.RUSSIAN
    val context = LocalContext.current
    fun label(ru: String, en: String) = if (isRussian) ru else en
    val today = LocalDate.now()
    val visible = remember(all, period, today) { weightsInPeriod(all, period, today) }
    val latest = all.lastOrNull { !LocalDate.parse(it.date).isAfter(today) }
    BackHandler(enabled = busy) {}
    LazyColumn(Modifier.padding(20.dp).testTag("weight-list"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "weight-overview") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                BackButton(english = !isRussian, enabled = !busy, onClick = onBack)
                Text(label("Вес", "Weight"), style = MaterialTheme.typography.headlineMedium)
                val daily = visible.asReversed().distinctBy { it.date }.asReversed()
                val current = latest?.kilograms ?: profileWeight
                if (current != null) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(formatDecimal(current, !isRussian) + label(" кг", " kg"), Modifier.weight(1f).testTag("latest-weight"),
                            style = MaterialTheme.typography.headlineSmall)
                        if (daily.size >= 2) {
                            val delta = daily.last().kilograms - daily.first().kilograms
                            Text((if (delta > 0) "+" else "") + formatDecimal(delta, !isRussian) +
                                label(" кг за период", " kg this period"), color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Text(latest?.let {
                        label("Последний замер", "Last measurement") + " · " + formatDiaryDate(LocalDate.parse(it.date), !isRussian)
                    } ?: label("Вес из профиля", "Weight from profile"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    WeightPeriod.entries.forEach { option ->
                        FilterChip(modifier = Modifier.weight(1f), selected = period == option, onClick = { period = option }, label = {
                            Text(when (option) {
                                WeightPeriod.WEEK -> label("Неделя", "Week")
                                WeightPeriod.MONTH -> label("Месяц", "Month")
                                WeightPeriod.ALL -> label("Всё", "All")
                            }, Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        })
                    }
                }
                if (visible.isEmpty()) {
                    Text(if (latest == null) label("Добавьте замер веса", "Add a weight measurement")
                        else label("За выбранный период нет замеров.", "No measurements in this period."))
                } else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(label("Динамика, кг", "Trend, kg"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Text(label("Замеров за период: ", "Measurements: ") + visible.size,
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (daily.size < visible.size) {
                        Text(label("Для каждого дня учитывается последний замер.", "Each day uses its last measurement."))
                    }
                    if (daily.size == 1) {
                        Text(label("Для сравнения нужен замер за другой день.", "Add a measurement on a different day to compare."))
                    } else {
                        WeightChart(daily, !isRussian)
                    }
                }
                Button(enabled = !busy, onClick = {
                    date = LocalDate.now().toString()
                    value = ""
                    originalWeight = null
                    editId = null
                    error = false
                    storageError = false
                    formOpen = true
                }, modifier = Modifier.fillMaxWidth()) { Text(label("Записать вес", "Log weight")) }
                if (storageError && !formOpen) Text(label("Не удалось сохранить изменение. Попробуйте ещё раз.", "Could not save the change. Please try again."), color = MaterialTheme.colorScheme.error)
                if (visible.isNotEmpty()) Text(label("История замеров", "Measurement history"), style = MaterialTheme.typography.titleMedium)
            }
        }
        items(visible.asReversed(), key = { it.id }) { measurement ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(formatDiaryDate(LocalDate.parse(measurement.date), !isRussian), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(formatDecimal(measurement.kilograms, !isRussian) + label(" кг", " kg"), Modifier.weight(1f))
                IconButton(enabled = !busy, onClick = {
                    editId = measurement.id
                    date = measurement.date
                    originalWeight = measurement.kilograms
                    value = formatDecimal(measurement.kilograms, !isRussian)
                    error = false
                    storageError = false
                    formOpen = true
                }) { Icon(painterResource(R.drawable.ic_edit_weight), label("Изменить вес", "Edit weight")) }
                IconButton(enabled = !busy, onClick = { deleteId = measurement.id }) {
                    Icon(painterResource(R.drawable.ic_delete_weight), label("Удалить замер веса", "Delete weight measurement"), tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
    if (formOpen) DiarySheet(
        busy = busy,
        onDismissRequest = { if (!busy) formOpen = false },
        title = { Text(if (editId == null) label("Записать вес", "Log weight") else label("Изменить вес", "Edit weight")) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val selected = runCatching { LocalDate.parse(date) }.getOrDefault(LocalDate.now())
            OutlinedButton(onClick = {
                DatePickerDialog(context, { _, year, month, day ->
                    date = LocalDate.of(year, month + 1, day).toString()
                    error = false
                }, selected.year, selected.monthValue - 1, selected.dayOfMonth).apply {
                    datePicker.maxDate = System.currentTimeMillis()
                }.show()
            }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text(label("Дата замера", "Measurement date") + ": " + formatDiaryDate(selected, !isRussian))
            }
            DiaryField(value, { value = it; error = false }, label = label("Вес, кг", "Weight, kg"),
                enabled = !busy, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
                error = if (error && !selected.isAfter(today))
                    label("Введите вес больше нуля.", "Enter a weight greater than zero.") else null)
            if (error && selected.isAfter(today)) Text(label("Выберите дату не позднее сегодняшней.", "Choose today or an earlier date."), color = MaterialTheme.colorScheme.error)
            if (storageError) Text(label("Не удалось сохранить изменение. Попробуйте ещё раз.", "Could not save the change. Please try again."), color = MaterialTheme.colorScheme.error)
        } },
        confirmButton = { DiaryAction(enabled = !busy, onClick = {
            val parsedDate = try { LocalDate.parse(date) } catch (_: DateTimeParseException) { null }
            val kilograms = originalWeight?.takeIf { value == formatDecimal(it, !isRussian) } ?: value.replace(',', '.').toDoubleOrNull()
            if (parsedDate == null || parsedDate.isAfter(LocalDate.now()) || kilograms == null || !kilograms.isFinite() || kilograms <= 0) {
                error = true
            } else {
                val item = WeightMeasurement(id = editId ?: 0, date = parsedDate.toString(), kilograms = kilograms)
                busy = true
                storageError = false
                scope.launch {
                    try {
                        withContext(Dispatchers.IO + NonCancellable) {
                            if (item.id == 0L) dao.insert(item) else dao.update(item)
                        }
                        formOpen = false
                    } catch (exception: kotlinx.coroutines.CancellationException) {
                        throw exception
                    } catch (_: Exception) {
                        storageError = true
                    } finally {
                        busy = false
                    }
                }
            }
        }) { Text(label("Сохранить", "Save")) } },
        dismissButton = { DiaryAction(secondary = true, enabled = !busy, onClick = { formOpen = false }) { Text(label("Отмена", "Cancel")) } },
    )
    deleteId?.let { measurementId ->
        DiarySheet(
        busy = busy,
        onDismissRequest = { if (!busy) deleteId = null },
            title = { Text(label("Удалить этот замер?", "Delete this measurement?")) },
            confirmButton = { DiaryAction(destructive = true, enabled = !busy, onClick = {
                    deleteId = null
                    busy = true
                    storageError = false
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO + NonCancellable) { dao.delete(measurementId) }
                        } catch (exception: kotlinx.coroutines.CancellationException) {
                            throw exception
                        } catch (_: Exception) {
                            storageError = true
                        } finally {
                            busy = false
                        }
                    }
                }) { Text(label("Удалить", "Delete")) } },
            dismissButton = { DiaryAction(secondary = true, onClick = { deleteId = null }) { Text(label("Отмена", "Cancel")) } },
        )
    }
}

internal fun weightTicks(low: Double, high: Double): List<Double> {
    val target = ((high - low) / 4).coerceAtLeast(0.1)
    val magnitude = Math.pow(10.0, kotlin.math.floor(kotlin.math.log10(target)))
    val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).first { it * magnitude >= target } * magnitude
    val start = kotlin.math.floor(low / step)
    val end = kotlin.math.ceil(high / step)
    val count = (end - start).toInt().coerceIn(2, 6)
    val base = if (end - start < 2) (start - 1).coerceAtLeast(0.0) else start
    return List(count + 1) { (base + it) * step }
}

@Composable
private fun WeightChart(measurements: List<WeightMeasurement>, english: Boolean) {
    val color = MaterialTheme.colorScheme.primary
    val first = LocalDate.parse(measurements.first().date)
    val last = LocalDate.parse(measurements.last().date)
    val span = ChronoUnit.DAYS.between(first, last).coerceAtLeast(1)
    val period = listOf(measurements.first(), measurements.last()).joinToString(" – ") {
        formatDiaryDate(LocalDate.parse(it.date), english)
    }
    val delta = measurements.last().kilograms - measurements.first().kilograms
    val change = formatDecimal(kotlin.math.abs(delta), english)
    val direction = when {
        change == "0" -> if (english) "weight unchanged" else "вес не изменился"
        delta > 0 -> if (english) "weight increased by $change kg" else "вес вырос на $change кг"
        else -> if (english) "weight decreased by $change kg" else "вес снизился на $change кг"
    }
    val ticks = weightTicks(measurements.minOf { it.kilograms }, measurements.maxOf { it.kilograms })
    val minimum = ticks.first()
    val range = ticks.last() - minimum
    val grid = MaterialTheme.colorScheme.outlineVariant
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.height(160.dp), verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.End) {
            for (tick in ticks.asReversed()) Text(formatDecimal(tick, english),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(Modifier.weight(1f)) {
            val labelWidth = 44.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale
            Canvas(Modifier.fillMaxWidth().height(160.dp).semantics {
                contentDescription = (if (english) "Weight trend, " else "Динамика веса, ") + period + ", " + direction
            }) {
                val margin = 12.dp.toPx()
                val inset = labelWidth.toPx() / 2
                for (i in ticks.indices) {
                    val y = margin + (size.height - 2 * margin) * i / ticks.lastIndex
                    drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                }
                val points = measurements.map {
                    val days = ChronoUnit.DAYS.between(first, LocalDate.parse(it.date))
                    Offset(
                        inset + (size.width - 2 * inset) * days.toFloat() / span.toFloat(),
                        margin + (size.height - 2 * margin) * (1f - ((it.kilograms - minimum) / range).toFloat()),
                    )
                }
                if (points.size > 1) {
                    val path = Path().apply {
                        moveTo(points.first().x, points.first().y)
                        points.drop(1).forEach { lineTo(it.x, it.y) }
                    }
                    drawPath(path, color, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))
                }
                points.forEach { drawCircle(color, radius = 4.dp.toPx(), center = it) }
                drawCircle(color, radius = 6.dp.toPx(), center = points.last())
            }
            val formatter = java.time.format.DateTimeFormatter.ofPattern(if (english) "M/d" else "d.MM")
            BoxWithConstraints(Modifier.fillMaxWidth().testTag("weight-date-range")) {
                val width = maxWidth - labelWidth
                val divisions = listOf(4, 2).firstOrNull {
                    width * (span / it).toFloat() / span.toFloat() >= labelWidth
                } ?: 1
                for (i in 0..divisions) {
                    val day = span * i / divisions
                    val position = Modifier.offset(x = width * day.toFloat() / span.toFloat()).width(labelWidth)
                    Text(first.plusDays(day).format(formatter),
                        if (i * 2 == divisions) position.testTag("weight-axis-middle") else position,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
