package com.niamniam.kbjy.diary

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.niamniam.kbjy.DiaryChoice
import com.niamniam.kbjy.R
import com.niamniam.kbjy.diaryMeals
import com.niamniam.kbjy.formatDiaryDate
import com.niamniam.kbjy.mealName
import java.time.LocalDate

@Composable
internal fun EntryDestination(
    date: LocalDate, english: Boolean, busy: Boolean, onDate: (LocalDate) -> Unit,
    meal: String? = null, onMeal: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val today = LocalDate.now()
    var picker by remember { mutableStateOf<DatePickerDialog?>(null) }
    DisposableEffect(Unit) { onDispose { picker?.dismiss() } }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onDate(date.minusDays(1)) }, enabled = !busy, modifier = Modifier.testTag("move-previous")) {
            Icon(painterResource(R.drawable.ic_nav_previous), if (english) "Previous date" else "Предыдущая дата")
        }
        OutlinedButton(onClick = {
            picker = DatePickerDialog(context, { _, y, m, d -> onDate(LocalDate.of(y, m + 1, d)) },
                date.year, date.monthValue - 1, date.dayOfMonth).apply {
                datePicker.maxDate = System.currentTimeMillis()
                show()
            }
        }, enabled = !busy, modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.medium) {
            Text(formatDiaryDate(date, english))
        }
        IconButton(onClick = { onDate(date.plusDays(1)) }, enabled = !busy && date < today,
            modifier = Modifier.testTag("move-next")) {
            Icon(painterResource(R.drawable.ic_nav_next), if (english) "Next date" else "Следующая дата")
        }
    }
    if (meal != null) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val columns = if (maxWidth >= 360.dp * scale) 4 else 2
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                diaryMeals.chunked(columns).forEach { choices ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        choices.forEach { id ->
                            DiaryChoice(mealName(id, english), id == meal, Modifier.weight(1f), enabled = !busy) {
                                onMeal(id)
                            }
                        }
                    }
                }
            }
        }
    }
}
