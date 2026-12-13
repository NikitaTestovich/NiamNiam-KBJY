package com.niamniam.kbjy.scanner

import com.niamniam.kbjy.formatDecimal
import com.niamniam.kbjy.data.StarterCatalog

import com.niamniam.kbjy.DiaryAction
import com.niamniam.kbjy.DiaryChoice
import com.niamniam.kbjy.DiaryField
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import com.niamniam.kbjy.data.Food

enum class ManualFoodUnit { GRAMS, MILLILITERS }

data class ManualFoodEntry(
    val name: String,
    val unit: ManualFoodUnit,
    val caloriesPer100: Double,
    val proteinPer100: Double,
    val fatPer100: Double,
    val carbsPer100: Double,
    val portion: Double,
    val isDrink: Boolean,
    val fromLabel: Boolean = false,
)

@Composable
fun ManualFoodScreen(
    onSave: (ManualFoodEntry) -> Unit,
    modifier: Modifier = Modifier,
    english: Boolean = false,
    recognized: ParsedLabel? = null,
    catalogOnly: Boolean = false,
    initialFood: Food? = null,
    onDelete: (() -> Unit)? = null,
    onReadLabel: (() -> Unit)? = null,
    onRecognitionApplied: () -> Unit = {},
    suggestedName: String = "",
    onChanged: (Boolean) -> Unit = {},
) {
    val initialName = initialFood?.let { StarterCatalog.displayName(it.name, english) } ?: suggestedName
    var name by rememberSaveable { mutableStateOf(initialName) }
    val usable = recognized?.takeIf { it.basis != null }
    fun display(value: Double?) = value?.let { formatDecimal(it, english) }.orEmpty()
    var perServing by rememberSaveable { mutableStateOf(usable?.basis == LabelBasis.PER_SERVING) }
    var labelServingSize by rememberSaveable { mutableStateOf("") }
    var calories by rememberSaveable { mutableStateOf(display(usable?.calories ?: initialFood?.caloriesPer100)) }
    var protein by rememberSaveable { mutableStateOf(display(usable?.protein ?: initialFood?.proteinPer100)) }
    var fat by rememberSaveable { mutableStateOf(display(usable?.fat ?: initialFood?.fatPer100)) }
    var carbs by rememberSaveable { mutableStateOf(display(usable?.carbs ?: initialFood?.carbohydratePer100)) }
    var portion by rememberSaveable { mutableStateOf(initialFood?.defaultPortion?.let(::display) ?: if (catalogOnly) "100" else "") }
    var unit by rememberSaveable {
        val milliliters = usable?.basis == LabelBasis.PER_100_MILLILITERS || initialFood?.unit in listOf("мл", "ml")
        mutableStateOf(if (milliliters) ManualFoodUnit.MILLILITERS else ManualFoodUnit.GRAMS)
    }
    var isDrink by rememberSaveable { mutableStateOf(initialFood?.defaultIsDrink ?: (usable?.basis == LabelBasis.PER_100_MILLILITERS)) }
    var attempted by rememberSaveable { mutableStateOf(false) }
    var showRecognitionNotice by rememberSaveable { mutableStateOf(recognized != null) }
    var fromLabel by rememberSaveable { mutableStateOf(usable != null) }
    val form = arrayListOf(name, calories, protein, fat, carbs, portion, labelServingSize,
        unit.name, isDrink.toString(), perServing.toString())
    val initialForm = rememberSaveable { form }
    SideEffect { onChanged(form != initialForm || showRecognitionNotice) }

    LaunchedEffect(recognized) {
        val label = recognized ?: return@LaunchedEffect
        showRecognitionNotice = true
        if (label.basis != null) {
            labelServingSize = ""
            fromLabel = true
            perServing = label.basis == LabelBasis.PER_SERVING
            when (label.basis) {
                LabelBasis.PER_100_GRAMS -> { unit = ManualFoodUnit.GRAMS; isDrink = false }
                LabelBasis.PER_100_MILLILITERS -> { unit = ManualFoodUnit.MILLILITERS; isDrink = true }
                LabelBasis.PER_SERVING -> Unit
            }
            calories = display(label.calories)
            protein = display(label.protein)
            fat = display(label.fat)
            carbs = display(label.carbs)
        }
        onRecognitionApplied()
    }

    fun number(value: String): Double? =
        value.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }

    fun read(text: String, original: Double?) = original?.takeIf { text == display(it) } ?: number(text)
    val stored = initialFood.takeUnless { showRecognitionNotice || perServing }
    val calorieValue = read(calories, stored?.caloriesPer100)
    val proteinValue = read(protein, stored?.proteinPer100)
    val fatValue = read(fat, stored?.fatPer100)
    val carbsValue = read(carbs, stored?.carbohydratePer100)
    val portionValue = read(portion, initialFood?.defaultPortion)?.takeIf { it > 0 }
    val labelSize = number(labelServingSize)?.takeIf { it > 0 }
    val multiplier = if (perServing && labelSize != null) 100.0 / labelSize else 1.0
    val valid = name.isNotBlank() && calorieValue != null && proteinValue != null &&
        fatValue != null && carbsValue != null && portionValue != null &&
        (!perServing || labelSize != null) && multiplier.isFinite() &&
        listOfNotNull(calorieValue, proteinValue, fatValue, carbsValue).all { (it * multiplier).isFinite() }
    val gramUnit = if (english) "g" else "г"
    val mlUnit = if (english) "ml" else "мл"
    val currentUnit = if (unit == ManualFoodUnit.GRAMS) gramUnit else mlUnit

    Column(
        modifier = modifier.fillMaxSize().imePadding().padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val title = if (initialFood == null) {
                if (english) "Add food" else "Добавить продукт"
            } else if (english) "Edit food" else "Изменить продукт"
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                onDelete?.let { com.niamniam.kbjy.DeleteSavedFoodButton(english, it) }
            }
            if (showRecognitionNotice) Text(if (english) "Check every recognized value against the label." else "Проверьте все распознанные значения по этикетке.")
            DiaryField(
                value = name,
                onValueChange = { name = it },
                label = if (english) "Name" else "Название",
                error = (if (english) "Enter a product name." else "Укажите название продукта.")
                    .takeIf { attempted && name.isBlank() },
            )
            Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DiaryChoice(if (english) "Per 100" else "На 100", !perServing, modifier = Modifier.weight(1f)) { perServing = false }
                DiaryChoice(if (english) "Per serving" else "На порцию", perServing, modifier = Modifier.weight(1f)) { perServing = true }
            }
            val nutritionBasis = if (perServing) {
                if (english) "Per serving on the label" else "На порцию с этикетки"
            } else if (english) "Values per 100 $currentUnit" else "На 100 $currentUnit"
            Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DiaryChoice(gramUnit, unit == ManualFoodUnit.GRAMS, modifier = Modifier.weight(1f)) { unit = ManualFoodUnit.GRAMS; isDrink = false }
                DiaryChoice(mlUnit, unit == ManualFoodUnit.MILLILITERS, modifier = Modifier.weight(1f)) { unit = ManualFoodUnit.MILLILITERS; isDrink = true }
            }
            onReadLabel?.let { readLabel ->
                DiaryAction(onClick = readLabel, secondary = true) {
                    Text(if (english) "Read nutrition label" else "Считать этикетку")
                }
            }
            Text(if (english) "Nutrition facts" else "Пищевая ценность", style = MaterialTheme.typography.titleMedium)
            Text(nutritionBasis, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (unit == ManualFoodUnit.MILLILITERS) {
                Row(Modifier.fillMaxWidth().toggleable(isDrink, role = Role.Checkbox, onValueChange = { isDrink = it }).padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Checkbox(checked = isDrink, onCheckedChange = null)
                    Text(if (english) "Count as a drink" else "Учесть как напиток")
                }
            }
            if (perServing) {
                NumberField(labelServingSize, { labelServingSize = it },
                    if (english) "Labeled serving size, $currentUnit" else "Размер порции с этикетки, $currentUnit",
                    attempted && labelSize == null, english)
            }
            NumberField(calories, { calories = it }, if (english) "Calories, kcal" else "Калории, ккал", attempted && calorieValue == null, english)
            NumberField(protein, { protein = it }, if (english) "Protein, g" else "Белки, г", attempted && proteinValue == null, english)
            NumberField(fat, { fat = it }, if (english) "Fat, g" else "Жиры, г", attempted && fatValue == null, english)
            NumberField(carbs, { carbs = it }, if (english) "Carbohydrates, g" else "Углеводы, г", attempted && carbsValue == null, english)
            val portionLabel = when {
                catalogOnly && english -> "Usual portion, $currentUnit"
                catalogOnly -> "Обычная порция, $currentUnit"
                english -> "Portion, $currentUnit"
                else -> "Порция, $currentUnit"
            }
            NumberField(portion, { portion = it }, portionLabel, attempted && portionValue == null, english)
            if (attempted && !valid) {
                Text(
                    if (perServing && labelSize == null) {
                        if (english) "Enter the labeled serving size." else "Укажите размер порции с этикетки."
                    } else if (english) "Enter a name, non-negative nutrition values and a portion greater than zero."
                    else "Укажите название, неотрицательные значения и порцию больше нуля.",
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        DiaryAction(onClick = {
            attempted = true
            if (valid) {
                onSave(ManualFoodEntry(if (initialFood != null && name == initialName) initialFood.name else name.trim(), unit, calorieValue!! * multiplier, proteinValue!! * multiplier,
                    fatValue!! * multiplier, carbsValue!! * multiplier, portionValue!!, isDrink, fromLabel))
            }
        }) {
            Text(if (english) "Save" else "Сохранить")
        }
    }
}

@Composable
private fun NumberField(value: String, onChange: (String) -> Unit, label: String, error: Boolean, english: Boolean) {
    DiaryField(
        value, onChange, label,
        error = (if (english) "Check this value." else "Проверьте значение.").takeIf { error },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}
