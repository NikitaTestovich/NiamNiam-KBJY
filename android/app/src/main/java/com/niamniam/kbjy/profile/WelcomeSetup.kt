package com.niamniam.kbjy.profile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.niamniam.kbjy.DiaryAction
import com.niamniam.kbjy.DiaryChoice
import com.niamniam.kbjy.DiaryField
import com.niamniam.kbjy.DEFAULT_WATER_GOAL_ML
import com.niamniam.kbjy.formatDecimal
import kotlin.math.round

@Composable
internal fun WelcomeSetup(store: ProfileStore, onFinish: (Profile, DailyGoal) -> Unit) {
    val focusManager = LocalFocusManager.current
    var draft by remember(store) { mutableStateOf(store.loadWelcomeDraft()) }
    var error by remember { mutableStateOf(false) }
    val english = draft.language == AppLanguage.ENGLISH
    fun label(ru: String, en: String) = if (english) en else ru
    val positiveError = label("Введите число больше нуля.", "Enter a number greater than zero.")
    fun update(next: WelcomeDraft) {
        if (next.step != draft.step) focusManager.clearFocus()
        draft = next
        store.saveWelcomeDraft(next)
        error = false
    }
    fun finish(skipMacros: Boolean) {
        val profile = draft.profile ?: return
        val goal = draft.goal(skipMacros) ?: return
        try {
            onFinish(profile, goal)
        } catch (_: ProfileDataException) {
            error = true
        } catch (_: IllegalStateException) {
            error = true
        }
    }
    val step = draft.step
    val previous = { update(draft.copy(step = step - 1)) }
    BackHandler(enabled = step > 1, onBack = previous)
    Column(
        Modifier.fillMaxSize().imePadding().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(label("Шаг $step из 4", "Step $step of 4"), color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelLarge)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(4) { index ->
                val color = if (index < step) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceContainerHighest
                Box(Modifier.weight(1f).height(4.dp).background(color, RoundedCornerShape(2.dp)))
            }
        }
        key(step) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val title = when (step) {
                    1 -> label("Язык и пол", "Language and sex")
                    2 -> label("Параметры и цель", "Your details and goal")
                    3 -> label("План по воде", "Water goal")
                    else -> label("Цели БЖУ", "Macronutrient goals")
                }
                Text(title, style = MaterialTheme.typography.headlineMedium)
                when (step) {
                    1 -> {
                        Text(label("Язык приложения", "App language"))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DiaryChoice("Русский", draft.language == AppLanguage.RUSSIAN, modifier = Modifier.weight(1f)) {
                                update(draft.copy(language = AppLanguage.RUSSIAN))
                            }
                            DiaryChoice("English", draft.language == AppLanguage.ENGLISH, modifier = Modifier.weight(1f)) {
                                update(draft.copy(language = AppLanguage.ENGLISH))
                            }
                        }
                        if (!draft.canAdvance()) Text(
                            label("Укажите язык и пол, чтобы продолжить.", "Set your language and sex to continue."),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(label("Пол для расчёта", "Sex for calculation"))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DiaryChoice(label("Женский", "Female"), draft.sex == Sex.FEMALE, modifier = Modifier.weight(1f)) {
                                update(draft.copy(sex = Sex.FEMALE))
                            }
                            DiaryChoice(label("Мужской", "Male"), draft.sex == Sex.MALE, modifier = Modifier.weight(1f)) {
                                update(draft.copy(sex = Sex.MALE))
                            }
                        }
                    }
                    2 -> {
                        Text(label("Эти данные нужны для расчёта дневной цели.", "These details help calculate your daily goal."),
                            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                        WelcomeField(label("Возраст", "Age"), draft.age, KeyboardType.Number, positiveError) { update(draft.copy(age = it)) }
                        WelcomeField(label("Рост, см", "Height, cm"), draft.height, errorMessage = positiveError) { update(draft.copy(height = it)) }
                        WelcomeField(label("Вес, кг", "Weight, kg"), draft.weight, errorMessage = positiveError) { update(draft.copy(weight = it)) }
                        WelcomeActivity(draft.activity, english) { update(draft.copy(activity = it)) }
                        WelcomeField(label("Цель, ккал", "Goal, kcal"), draft.calories, errorMessage = positiveError) { update(draft.copy(calories = it)) }
                        draft.estimatedMaintenance?.let { maintenance ->
                            val amount = formatDecimal(round(maintenance), english)
                            Text(label("Расчёт поддержания · $amount ккал", "Estimated maintenance · $amount kcal"),
                                style = MaterialTheme.typography.bodyMedium)
                            OutlinedButton(onClick = { update(draft.copy(calories = amount)) }) {
                                Text(label("Подставить расчёт поддержания", "Use maintenance estimate"))
                            }
                        }
                    }
                    3 -> {
                        WelcomeField(label("Дневной объём, мл", "Daily volume, ml"), draft.water, errorMessage = positiveError) { update(draft.copy(water = it)) }
                        OutlinedButton(onClick = {
                            update(draft.copy(water = formatDecimal(DEFAULT_WATER_GOAL_ML, english)))
                        }) { Text(label("Использовать 2 000 мл", "Use 2,000 ml")) }
                    }
                    else -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (mode in MacroMode.entries) {
                                DiaryChoice(
                                    if (mode == MacroMode.GRAMS) label("Граммы", "Grams") else label("Проценты", "Percent"),
                                    draft.macroMode == mode,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    update(draft.switchMacroMode(mode))
                                }
                            }
                        }
                        val unit = if (draft.macroMode == MacroMode.PERCENT) "%" else label("г", "g")
                        val macroError = label("Введите число от 0 и выше.", "Enter zero or a positive number.")
                        WelcomeField(label("Белки, $unit", "Protein, $unit"), draft.protein, errorMessage = macroError, allowZero = true) { update(draft.copy(protein = it)) }
                        WelcomeField(label("Жиры, $unit", "Fat, $unit"), draft.fat, errorMessage = macroError, allowZero = true) { update(draft.copy(fat = it)) }
                        WelcomeField(label("Углеводы, $unit", "Carbohydrates, $unit"), draft.carbs, errorMessage = macroError, allowZero = true) { update(draft.copy(carbs = it)) }
                        if (draft.macroMode == MacroMode.PERCENT) {
                            val total = draft.percentTotal
                            Text(if (total == null) label("Введите три значения, чтобы увидеть сумму.", "Enter all three values to see the total.")
                                else label("Итого ${formatDecimal(total, english)}% из 100%.", "Total: ${formatDecimal(total, english)}% out of 100%."),
                                color = if (total != null && kotlin.math.abs(total - 100) >= 0.0001)
                                    MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        if (step == 2) {
            DiaryAction(onClick = previous, secondary = true) { Text(label("Назад", "Back")) }
        } else if (step > 2) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = previous) { Text(label("Назад", "Back")) }
                if (step >= 3) {
                    TextButton(onClick = {
                        if (step == 3) update(draft.copy(step = 4, water = "")) else finish(skipMacros = true)
                    }) { Text(label("Пропустить", "Skip")) }
                }
            }
        }
        if (error) Text(label("Не удалось сохранить настройки. Повторите попытку.", "Couldn't save your settings. Try again."),
            color = MaterialTheme.colorScheme.error)
        DiaryAction(
            enabled = draft.canAdvance(),
            onClick = { if (step == 4) finish(skipMacros = false) else update(draft.copy(step = step + 1)) },
        ) {
            Text(if (step == 4) label("Завершить настройку", "Finish setup") else label("Далее", "Next"))
        }
    }
}

@Composable
private fun WelcomeField(label: String, value: String, type: KeyboardType = KeyboardType.Decimal,
                         errorMessage: String? = null, allowZero: Boolean = false, onChange: (String) -> Unit) {
    val number = if (type == KeyboardType.Number) value.trim().toIntOrNull()?.toDouble()
        else value.trim().replace(',', '.').toDoubleOrNull()
    val invalid = errorMessage != null && value.isNotBlank() && (number == null || !number.isFinite() || number < 0 || (!allowZero && number == 0.0))
    DiaryField(value, onChange, label, error = errorMessage.takeIf { invalid },
        keyboardOptions = KeyboardOptions(keyboardType = type))
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun WelcomeActivity(value: Double?, english: Boolean, onChange: (Double) -> Unit) {
    val choices = if (english) {
        listOf("Sedentary", "Light activity", "Moderate activity", "High activity")
    } else listOf("Малоподвижный", "Лёгкая активность", "Умеренная активность", "Высокая активность")
    val factors = listOf(1.2, 1.375, 1.55, 1.725)
    val display = value?.let { choices.getOrNull(factors.indexOf(it)) }
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        DiaryField(
            value = display.orEmpty(),
            onValueChange = {},
            readOnly = true,
            label = if (english) "Activity level" else "Уровень активности",
            trailing = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            factors.zip(choices).forEach { (factor, title) ->
                DropdownMenuItem(text = { Text(title) }, onClick = { onChange(factor); expanded = false })
            }
        }
    }
}
