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
    labelPreview: (@Composable () -> Unit)? = null,
    scannedFoodActions: (@Composable () -> Unit)? = null,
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
    var confirmBasis by rememberSaveable { mutableStateOf(false) }
    var conflicts by rememberSaveable { mutableStateOf(emptyList<LabelField>()) }
    var confirmed by rememberSaveable { mutableStateOf(emptyList<LabelField>()) }
    val form = arrayListOf(name, calories, protein, fat, carbs, portion, labelServingSize,
        unit.name, isDrink.toString(), perServing.toString())
    val initialForm = rememberSaveable { form }
    SideEffect { onChanged(form != initialForm || showRecognitionNotice) }

    LaunchedEffect(recognized) {
        val label = recognized ?: return@LaunchedEffect
        showRecognitionNotice = true
        attempted = false
        confirmBasis = label.basis == null
        conflicts = label.conflicts.toList()
        confirmed = emptyList()
        if (label.basis == null && fromLabel) {
            // A second photo with an unreadable header must not leave the old label in the form.
            calories = ""
            protein = ""
            fat = ""
            carbs = ""
            labelServingSize = ""
            perServing = false
            fromLabel = false
        } else if (label.basis != null) {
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
    val basis = when {
        confirmBasis -> null
        perServing -> LabelBasis.PER_SERVING
        unit == ManualFoodUnit.MILLILITERS -> LabelBasis.PER_100_MILLILITERS
        else -> LabelBasis.PER_100_GRAMS
    }
    val issues = if (showRecognitionNotice) reviewLabel(
        ParsedLabel(basis, calorieValue, proteinValue, fatValue, carbsValue, conflicts.toSet())
    ).filterNot { it.field in confirmed }.associateBy { it.field } else emptyMap()
    fun chooseBasis() {
        confirmBasis = false
        conflicts = conflicts - LabelField.BASIS
        confirmed = emptyList()
    }
    val valid = !confirmBasis && issues.values.none { it.reason == IssueReason.RANGE } &&
        name.isNotBlank() && calorieValue != null && proteinValue != null &&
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
            scannedFoodActions?.invoke()
            if (showRecognitionNotice) Text(if (english) "Check every recognized value against the label." else "Проверьте все распознанные значения по этикетке.")
            DiaryField(
                value = name,
                onValueChange = { name = it },
                label = if (english) "Name" else "Название",
                error = (if (english) "Enter a product name." else "Укажите название продукта.")
                    .takeIf { attempted && name.isBlank() },
            )
            if (confirmBasis) {
                val conflict = LabelField.BASIS in conflicts
                Text(when {
                    conflict && english -> "Conflicting headings. Choose the correct column."
                    conflict -> "Заголовки не совпадают. Выберите нужную колонку."
                    english -> "Choose the amount these values refer to."
                    else -> "Уточните, для какого количества указаны значения."
                }, color = MaterialTheme.colorScheme.error)
            }
            Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DiaryChoice(if (english) "Per 100" else "На 100", !confirmBasis && !perServing, modifier = Modifier.weight(1f)) { chooseBasis(); perServing = false }
                DiaryChoice(if (english) "Per serving" else "На порцию", !confirmBasis && perServing, modifier = Modifier.weight(1f)) { chooseBasis(); perServing = true }
            }
            val nutritionBasis = if (perServing) {
                if (english) "Per serving on the label" else "На порцию с этикетки"
            } else if (english) "Values per 100 $currentUnit" else "На 100 $currentUnit"
            Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DiaryChoice(gramUnit, unit == ManualFoodUnit.GRAMS, modifier = Modifier.weight(1f)) { confirmed = emptyList(); unit = ManualFoodUnit.GRAMS; isDrink = false }
                DiaryChoice(mlUnit, unit == ManualFoodUnit.MILLILITERS, modifier = Modifier.weight(1f)) { confirmed = emptyList(); unit = ManualFoodUnit.MILLILITERS; isDrink = true }
            }
            labelPreview?.invoke()
            onReadLabel?.let { readLabel ->
                DiaryAction(onClick = readLabel, secondary = true) {
                    if (labelPreview != null) Text(if (english) "Retake" else "Переснять")
                    else Text(if (english) "Read nutrition label" else "Считать этикетку")
                }
            }
            Text(if (english) "Nutrition facts" else "Пищевая ценность", style = MaterialTheme.typography.titleMedium)
            if (!confirmBasis) Text(nutritionBasis, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            @Composable
            fun nutrient(field: LabelField, text: String, label: String, invalid: Boolean, update: (String) -> Unit) {
                val reason = issues[field]?.reason
                val hint = when (reason) {
                    IssueReason.CONFLICT -> if (english) "Conflicting values. Enter the correct one." else "Значения не совпадают. Введите верное."
                    IssueReason.MISSING -> if (english) "Value missing. Enter it from the label." else "Значение не распознано. Введите его с этикетки."
                    IssueReason.RANGE -> if (english) "More than 100 g per 100 g. Check the label." else "Больше 100 г на 100 г. Сверьте с этикеткой."
                    null -> null
                }
                NumberField(text, {
                    conflicts = conflicts - field
                    confirmed = confirmed - field
                    update(it)
                }, label, attempted && invalid, english, hint)
                if (reason == IssueReason.RANGE) {
                    androidx.compose.material3.TextButton(onClick = { confirmed = confirmed + field }) {
                        Text(if (english) "I checked this value" else "Значение проверено")
                    }
                }
            }
            nutrient(LabelField.CALORIES, calories, if (english) "Calories, kcal" else "Калории, ккал", calorieValue == null) { calories = it }
            nutrient(LabelField.PROTEIN, protein, if (english) "Protein, g" else "Белки, г", proteinValue == null) { protein = it }
            nutrient(LabelField.FAT, fat, if (english) "Fat, g" else "Жиры, г", fatValue == null) { fat = it }
            nutrient(LabelField.CARBS, carbs, if (english) "Carbohydrates, g" else "Углеводы, г", carbsValue == null) { carbs = it }
            val portionLabel = when {
                catalogOnly && english -> "Usual portion, $currentUnit"
                catalogOnly -> "Обычная порция, $currentUnit"
                english -> "Portion, $currentUnit"
                else -> "Порция, $currentUnit"
            }
            NumberField(portion, { portion = it }, portionLabel, attempted && portionValue == null, english)
            if (attempted && !valid) {
                Text(
                    if (confirmBasis || issues.values.any { it.reason == IssueReason.RANGE }) {
                        if (english) "Review the highlighted fields." else "Проверьте выделенные поля."
                    } else if (perServing && labelSize == null) {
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
private fun NumberField(value: String, onChange: (String) -> Unit, label: String, error: Boolean, english: Boolean, hint: String? = null) {
    DiaryField(
        value, onChange, label,
        error = hint ?: (if (english) "Check this value." else "Проверьте значение.").takeIf { error },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}
