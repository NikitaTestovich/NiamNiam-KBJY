package com.niamniam.kbjy.diary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
    val displayedName = StarterCatalog.displayName(entry.name, english)
    val displayedAmount = formatDecimal(entry.amount, english)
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
            entry.drinkMl == 0.0 -> 0.0
            entry.unit == "мл" || entry.unit == "ml" -> it
            entry.amount > 0 -> entry.drinkMl / entry.amount * it
            else -> Double.NaN
        }
    }?.takeIf { it.isFinite() && it >= 0 }
    val valid = name.isNotBlank() && quantity != null && kcal != null && proteins != null && fats != null && carbohydrates != null && volume != null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (english) "Edit entry" else "Изменить запись") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (english) "Nutrition values per 100 ${entry.unit}." else "Пищевая ценность на 100 ${entry.unit}.")
                OutlinedTextField(name, { name = it }, label = { Text(if (english) "Name" else "Название") })
                OutlinedTextField(amount, { amount = it }, label = { Text((if (english) "Amount" else "Количество") + " (${entry.unit})") })
                OutlinedTextField(calories, { calories = it }, label = { Text(if (english) "Calories, kcal" else "Калории, ккал") })
                OutlinedTextField(protein, { protein = it }, label = { Text(if (english) "Protein, g" else "Белки, г") })
                OutlinedTextField(fat, { fat = it }, label = { Text(if (english) "Fat, g" else "Жиры, г") })
                OutlinedTextField(carbs, { carbs = it }, label = { Text(if (english) "Carbohydrates, g" else "Углеводы, г") })
                if (entry.drinkMl > 0 && volume != null) {
                    Text((if (english) "Fluid: %.2f ml" else "Жидкость: %.2f мл").format(volume))
                }
                if (error) Text(if (english) "Could not save. Try again." else "Не удалось сохранить. Попробуйте ещё раз.")
            }
        },
        confirmButton = {
            TextButton(enabled = valid && !busy, onClick = {
                onSave(entry.copy(name = if (name == displayedName) entry.name else name.trim(), amount = quantity!!, calories = kcal!!,
                    protein = proteins!!, fat = fats!!, carbohydrate = carbohydrates!!, drinkMl = volume!!))
            }) { Text(if (english) "Save" else "Сохранить") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(if (english) "Cancel" else "Отмена") } },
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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (english) "Edit water entry" else "Изменить запись воды") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(if (english) "Water volume, ml" else "Объём воды, мл") },
                    singleLine = true,
                    enabled = !busy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                if (error) Text(if (english) "Could not save. Try again." else "Не удалось сохранить. Попробуйте ещё раз.",
                    color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && volume != null && amount != null, onClick = {
                onSave(entry.copy(drinkMl = checkNotNull(volume), amount = checkNotNull(amount)))
            }) { Text(if (english) "Save" else "Сохранить") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(if (english) "Cancel" else "Отмена") } },
    )
}
