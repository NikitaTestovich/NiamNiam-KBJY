package com.niamniam.kbjy

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.niamniam.kbjy.profile.DailyGoal
import kotlin.math.abs

@Composable
private fun macroColors(): List<Color> = if (MaterialTheme.colorScheme.surface.luminance() < 0.4f) {
    listOf(Color(0xFFAFCCFF), Color(0xFFFFBE80), Color(0xFFB3DAA0))
} else {
    listOf(Color(0xFF245BB2), Color(0xFF9A4D0C), Color(0xFF376C31))
}

@Composable
fun TodaySummary(totals: DiaryItem, goal: DailyGoal?, english: Boolean, emptyDay: Boolean = false, onSetGoals: (() -> Unit)? = null) {
    val scheme = MaterialTheme.colorScheme
    val target = goal?.calories?.takeIf { it.isFinite() && it > 0 }
    val difference = target?.minus(totals.calories)
    val gap = difference?.let { formatDecimal(abs(it), english) }
    val reached = gap == "0"
    val over = difference != null && difference < 0 && !reached
    val kcal = if (english) "kcal" else "ккал"
    val amount = java.text.NumberFormat.getNumberInstance(if (english) java.util.Locale.US else java.util.Locale.forLanguageTag("ru")).apply {
        maximumFractionDigits = 2
        roundingMode = java.math.RoundingMode.HALF_UP
    }.format(java.math.BigDecimal.valueOf(totals.calories))
    val calorieLabel = when {
        over -> if (english) "+$gap\u00A0kcal over goal" else "Выше цели на $gap\u00A0ккал"
        reached -> if (english) "Goal reached" else "Цель достигнута"
        english -> "$gap\u00A0kcal left"
        else -> "Осталось $gap\u00A0ккал"
    }

    val values = listOf(totals.protein, totals.fat, totals.carbohydrate)
    val targets = goal?.takeIf { it.hasMacroGoals }?.let { listOf(it.protein, it.fat, it.carbohydrate) }
    Surface(
        Modifier.fillMaxWidth().testTag("calorie-summary"),
        shape = MaterialTheme.shapes.large,
        color = if (over) scheme.errorContainer else scheme.primaryContainer,
        contentColor = if (over) scheme.onErrorContainer else scheme.onPrimaryContainer,
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (emptyDay) {
                if (target != null) {
                    val plan = formatDecimal(target, english)
                    Text(if (english) "Daily goal · $plan kcal" else "Цель на день · $plan ккал",
                        style = MaterialTheme.typography.titleMedium)
                } else if (onSetGoals != null) {
                    TextButton(onClick = onSetGoals) { Text(if (english) "Set goals" else "Настроить цели") }
                }
                Text(if (english) "Add your first meal" else "Добавьте первый приём пищи",
                    style = MaterialTheme.typography.bodyMedium)
                if (targets == null) return@Column
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(amount, Modifier.testTag("calories-consumed"), style = MaterialTheme.typography.headlineMedium)
                        Text(if (english) "kcal today" else "ккал за день", style = MaterialTheme.typography.labelLarge)
                    }
                    if (target == null) {
                        if (onSetGoals == null) Text(if (english) "No daily goal" else "Цель не задана")
                        else TextButton(onClick = onSetGoals, modifier = Modifier.weight(1f)) {
                            Text(if (english) "Set goals" else "Настроить цели")
                        }
                    } else {
                        Column(Modifier.weight(1.25f), horizontalAlignment = Alignment.End) {
                            val plan = formatDecimal(target, english)
                            Text(if (english) "Goal $plan\u00A0$kcal" else "Цель $plan\u00A0$kcal", style = MaterialTheme.typography.bodyMedium)
                            Text(calorieLabel, style = MaterialTheme.typography.titleSmall,
                                textAlign = androidx.compose.ui.text.style.TextAlign.End)
                        }
                    }
                }
                if (target != null) LinearProgressIndicator(
                    progress = { if (reached) 1f else (totals.calories / target).coerceIn(0.0, 1.0).toFloat() },
                    modifier = Modifier.fillMaxWidth(), color = if (over) scheme.error else scheme.primary,
                    trackColor = scheme.onSurface.copy(alpha = 0.12f),
                )
            }
            val shown = if (emptyDay) targets ?: return@Column else values
            val comparison = targets.takeUnless { emptyDay }
            BoxWithConstraints(Modifier.fillMaxWidth().testTag("macro-legend")) {
                val compact = maxWidth >= 280.dp * LocalDensity.current.fontScale
                if (compact) {
                    MacroColumns(shown, comparison, english)
                } else Column {
                    val colors = macroColors()
                    val labels = if (english) listOf("Protein", "Fat", "Carbohydrates") else listOf("Белки", "Жиры", "Углеводы")
                    labels.forEachIndexed { index, label ->
                        MacroLegendRow(label, shown[index], comparison?.get(index), english, colors[index], false)
                    }
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun MacroLegendRow(name: String, value: Double, goal: Double?, english: Boolean, color: Color, compact: Boolean) {
    val grams = if (english) "g" else "г"
    val facts = buildAnnotatedString {
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(formatDecimal(value, english)) }
        withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) {
            if (goal != null) append(" / ${formatDecimal(goal, english)}")
            append(" $grams")
        }
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        if (compact) {
            Text(name, style = MaterialTheme.typography.labelMedium, color = color)
            Text(facts, style = MaterialTheme.typography.labelLarge)
        } else FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(7.dp).background(color, CircleShape))
                Text(name, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.width(3.dp))
            }
            Text(facts, style = MaterialTheme.typography.bodyMedium)
        }
        if (goal != null) {
            val difference = goal - value
            val amount = formatDecimal(abs(difference), english)
            val over = difference < 0 && amount != "0"
            if (goal > 0.0) LinearProgressIndicator(
                progress = { (value / goal).coerceIn(0.0, 1.0).toFloat() },
                color = if (over) MaterialTheme.colorScheme.error else color,
                trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).height(3.dp),
            )
            Text(when {
                amount == "0" -> if (english) "Goal reached" else "Цель достигнута"
                over -> "+$amount\u00A0$grams"
                english -> "$amount\u00A0g left"
                else -> "Ещё $amount\u00A0г"
            }, Modifier.padding(start = if (compact) 0.dp else 13.dp).semantics {
                if (over) contentDescription = if (english) "$amount g above goal" else "На $amount г выше цели"
            }, style = MaterialTheme.typography.bodySmall,
                color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun MacroColumns(shown: List<Double>, comparison: List<Double>?, english: Boolean) {
    val colors = macroColors()
    val labels = if (english) listOf("Protein", "Fat", "Carbohydrates") else listOf("Белки", "Жиры", "Углеводы")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { index, label ->
            Box(Modifier.weight(1f)) {
                MacroLegendRow(label, shown[index], comparison?.get(index), english, colors[index], true)
            }
        }
    }
}
