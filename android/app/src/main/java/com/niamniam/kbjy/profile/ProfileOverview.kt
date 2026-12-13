package com.niamniam.kbjy.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.niamniam.kbjy.BackButton
import com.niamniam.kbjy.DiaryAction
import com.niamniam.kbjy.formatDecimal
import java.time.LocalDate

@Composable
internal fun ProfileOverview(
    state: ProfileState,
    weight: CurrentWeight,
    onEdit: (ProfileSection) -> Unit,
    onManageWeight: () -> Unit,
    onBack: () -> Unit,
) {
    val profile = state.profile
    val english = profile.language == AppLanguage.ENGLISH
    fun label(ru: String, en: String) = if (english) en else ru
    fun amount(value: Double?, unit: String) = value?.let { "${formatDecimal(it, english)} $unit" } ?: "—"
    val goal = goalForDate(state.goals, LocalDate.now())
    val activity = when (profile.activityFactor) {
        1.2 -> label("Малоподвижный", "Sedentary")
        1.375 -> label("Лёгкая активность", "Light activity")
        1.55 -> label("Умеренная активность", "Moderate activity")
        1.725 -> label("Высокая активность", "High activity")
        else -> formatDecimal(profile.activityFactor, english)
    }
    val grams = label("г", "g")
    val shownGoal = goal?.takeIf { it.hasMacroGoals }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        BackButton(english, onClick = onBack)
        Text(label("Профиль", "Profile"), style = MaterialTheme.typography.headlineMedium)
        ProfileSummaryCard(label("Личные параметры", "Personal details"), listOf(
            label("Язык приложения", "App language") to label("Русский", "English"),
            label("Пол для расчёта", "Sex for calculation") to
                if (profile.sex == Sex.FEMALE) label("Женский", "Female") else label("Мужской", "Male"),
            label("Возраст", "Age") to profile.age.toString(),
            label("Рост", "Height") to amount(profile.heightCm, label("см", "cm")),
            label("Вес", "Weight") to amount(weight.kilograms, label("кг", "kg")),
            label("Уровень активности", "Activity level") to activity,
        )) {
            weight.measurementDate?.let { date ->
                Text(label("Последний замер: ", "Last measurement: ") + com.niamniam.kbjy.formatDiaryDate(date, english), style = MaterialTheme.typography.bodySmall)
            }
            DiaryAction(onClick = onManageWeight, secondary = true) { Text(label("Изменить вес", "Change weight")) }
            DiaryAction(onClick = { onEdit(ProfileSection.DETAILS) }, secondary = true) {
                Text(label("Изменить параметры", "Edit details"))
            }
        }
        ProfileSummaryCard(label("Дневные цели", "Daily goals"), listOf(
            label("Калории", "Calories") to amount(goal?.calories, label("ккал", "kcal")),
            label("Белки", "Protein") to amount(shownGoal?.proteinTarget, grams),
            label("Жиры", "Fat") to amount(shownGoal?.fatTarget, grams),
            label("Углеводы", "Carbohydrates") to amount(shownGoal?.carbohydrateTarget, grams),
            label("Вода", "Water") to amount(goal?.waterMl, label("мл", "ml")),
        )) {
            DiaryAction(onClick = { onEdit(ProfileSection.GOALS) }) { Text(label("Изменить цели", "Edit goals")) }
        }
    }
}

@Composable
private fun ProfileSummaryCard(title: String, values: List<Pair<String, String>>, actions: @Composable () -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            values.forEach { (label, value) ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(value, Modifier.weight(1f), textAlign = TextAlign.End)
                }
            }
            actions()
        }
    }
}
