package com.niamniam.kbjy.diary

import com.niamniam.kbjy.DiarySheet
import com.niamniam.kbjy.DiaryField
import com.niamniam.kbjy.DiaryAction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.niamniam.kbjy.data.DiaryEntry
import com.niamniam.kbjy.data.StarterCatalog
import com.niamniam.kbjy.data.hasNoNutrition
import com.niamniam.kbjy.data.isWaterEntry
import com.niamniam.kbjy.formatDecimal
import com.niamniam.kbjy.displayUnit
import com.niamniam.kbjy.data.mealId
import com.niamniam.kbjy.data.movedTo
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun DiaryEntryEditor(
    entry: DiaryEntry,
    english: Boolean,
    onDismiss: () -> Unit,
    onUpdate: suspend (DiaryEntry) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var busy by remember(entry.id) { mutableStateOf(false) }
    var error by rememberSaveable(entry.id) { mutableStateOf(false) }
    EditEntryDialog(
        entry = entry,
        english = english,
        busy = busy,
        error = error,
        onDismiss = { if (!busy) onDismiss() },
        onSave = { updated ->
            if (!busy) {
                busy = true
                error = false
                scope.launch {
                    try {
                        onUpdate(updated)
                        onDismiss()
                    } catch (exception: CancellationException) {
                        throw exception
                    } catch (_: Exception) {
                        error = true
                    } finally {
                        busy = false
                    }
                }
            }
        },
    )
}

@Composable
private fun EditEntryDialog(entry: DiaryEntry, english: Boolean, busy: Boolean, error: Boolean, onDismiss: () -> Unit, onSave: (DiaryEntry) -> Unit) {
    if (entry.isWaterEntry() && entry.drinkMl > 0 && entry.hasNoNutrition()) {
        EditWaterDialog(entry, english, busy, error, onDismiss, onSave)
        return
    }
    var targetDate by rememberSaveable(entry.id) { mutableStateOf(entry.date) }
    var meal by rememberSaveable(entry.id) { mutableStateOf(entry.meal.mealId()) }
    val displayedName = StarterCatalog.displayName(entry.name, english)
    val displayedAmount = formatDecimal(entry.amount, english)
    val unit = displayUnit(entry.unit, english)
    var name by rememberSaveable(entry.id) { mutableStateOf(displayedName) }
    var amount by rememberSaveable(entry.id) { mutableStateOf(displayedAmount) }
    fun per100(value: Double): String = if (entry.amount > 0) formatDecimal(value / entry.amount * 100, english) else ""
    var calories by rememberSaveable(entry.id) { mutableStateOf(per100(entry.calories)) }
    var protein by rememberSaveable(entry.id) { mutableStateOf(per100(entry.protein)) }
    var fat by rememberSaveable(entry.id) { mutableStateOf(per100(entry.fat)) }
    var carbs by rememberSaveable(entry.id) { mutableStateOf(per100(entry.carbohydrate)) }
    fun number(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
    val quantity = (if (amount == displayedAmount) entry.amount else number(amount))?.takeIf { it > 0 }
    fun scaled(text: String, original: Double): Double? {
        val portion = quantity ?: return null
        if (text == per100(original) && entry.amount > 0) return (original * (portion / entry.amount)).takeIf { it.isFinite() }
        val value = number(text) ?: return null
        return (value / 100 * portion).takeIf { it.isFinite() }
    }
    val kcal = scaled(calories, entry.calories)
    val proteins = scaled(protein, entry.protein)
    val fats = scaled(fat, entry.fat)
    val carbohydrates = scaled(carbs, entry.carbohydrate)
    val volume = quantity?.let {
        when {
            it == entry.amount -> entry.drinkMl
            entry.drinkMl == 0.0 -> 0.0
            entry.unit == "мл" || entry.unit == "ml" -> it
            entry.amount > 0 -> entry.drinkMl / entry.amount * it
            else -> Double.NaN
        }
    }?.takeIf { it.isFinite() && it >= 0 }
    val valid = name.isNotBlank() && quantity != null && kcal != null && proteins != null && fats != null && carbohydrates != null && volume != null
    DiarySheet(
        busy = busy,
        onDismissRequest = onDismiss,
        title = { Text(if (english) "Edit entry" else "Изменить запись") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EntryDestination(LocalDate.parse(targetDate), english, busy, { targetDate = it.toString() }, meal, { meal = it })
                Text(if (english) "Nutrition values per 100 $unit." else "Пищевая ценность на 100 $unit.")
                DiaryField(name, { name = it }, label = if (english) "Name" else "Название")
                DiaryField(amount, { amount = it }, label = (if (english) "Amount" else "Количество") + " ($unit)")
                DiaryField(calories, { calories = it }, label = if (english) "Calories, kcal" else "Калории, ккал")
                DiaryField(protein, { protein = it }, label = if (english) "Protein, g" else "Белки, г")
                DiaryField(fat, { fat = it }, label = if (english) "Fat, g" else "Жиры, г")
                DiaryField(carbs, { carbs = it }, label = if (english) "Carbohydrates, g" else "Углеводы, г")
                if (entry.drinkMl > 0 && volume != null) {
                    val fluid = formatDecimal(volume, english)
                    Text(if (english) "Fluid: $fluid ml" else "Жидкость: $fluid мл")
                }
                if (error) Text(if (english) "Could not save. Try again." else "Не удалось сохранить. Попробуйте ещё раз.")
            }
        },
        confirmButton = {
            DiaryAction(enabled = valid && !busy, onClick = {
                onSave(entry.movedTo(LocalDate.parse(targetDate), meal).copy(
                    name = if (name == displayedName) entry.name else name.trim(), amount = quantity!!, calories = kcal!!,
                    protein = proteins!!, fat = fats!!, carbohydrate = carbohydrates!!, drinkMl = volume!!))
            }) { Text(if (english) "Save" else "Сохранить") }
        },
        dismissButton = { DiaryAction(secondary = true, enabled = !busy, onClick = onDismiss) { Text(if (english) "Cancel" else "Отмена") } },
    )
}

@Composable
private fun EditWaterDialog(
    entry: DiaryEntry,
    english: Boolean,
    busy: Boolean,
    error: Boolean,
    onDismiss: () -> Unit,
    onSave: (DiaryEntry) -> Unit,
) {
    var targetDate by rememberSaveable(entry.id) { mutableStateOf(entry.date) }
    val displayedVolume = formatDecimal(entry.drinkMl, english)
    var text by rememberSaveable(entry.id) { mutableStateOf(displayedVolume) }
    val volume = (if (text == displayedVolume) entry.drinkMl else text.trim().replace(',', '.').toDoubleOrNull())
        ?.takeIf { it.isFinite() && it > 0 }
    val amount = volume?.let {
        when {
            it == entry.drinkMl -> entry.amount
            entry.unit == "мл" || entry.unit == "ml" -> it
            else -> entry.amount * (it / entry.drinkMl)
        }
    }?.takeIf { it.isFinite() && it > 0 }
    DiarySheet(
        busy = busy,
        onDismissRequest = onDismiss,
        title = { Text(if (english) "Edit water entry" else "Изменить запись воды") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EntryDestination(LocalDate.parse(targetDate), english, busy, { targetDate = it.toString() })
                DiaryField(
                    value = text,
                    onValueChange = { text = it },
                    label = if (english) "Water volume, ml" else "Объём воды, мл",
                    enabled = !busy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                if (error) Text(if (english) "Could not save. Try again." else "Не удалось сохранить. Попробуйте ещё раз.",
                    color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            DiaryAction(enabled = !busy && volume != null && amount != null, onClick = {
                onSave(entry.movedTo(LocalDate.parse(targetDate), entry.meal)
                    .copy(drinkMl = checkNotNull(volume), amount = checkNotNull(amount)))
            }) { Text(if (english) "Save" else "Сохранить") }
        },
        dismissButton = { DiaryAction(secondary = true, enabled = !busy, onClick = onDismiss) { Text(if (english) "Cancel" else "Отмена") } },
    )
}
