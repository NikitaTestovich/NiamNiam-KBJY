package com.niamniam.kbjy

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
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
fun TodaySummary(totals: DiaryItem, goal: DailyGoal?, english: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val target = goal?.calories?.takeIf { it.isFinite() && it > 0 }
    val difference = target?.minus(totals.calories)
    val gap = difference?.let { formatDecimal(abs(it), english) }
    val reached = gap == "0"
    val over = difference != null && difference < 0 && !reached
    val kcal = if (english) "kcal" else "ккал"
    val amount = when {
        gap == null -> formatDecimal(totals.calories, english)
        over -> "+$gap"
        else -> gap
    }
    val calorieLabel = when {
        difference == null -> if (english) "kcal today" else "ккал за день"
        over -> if (english) "kcal over goal" else "ккал выше цели"
        reached -> if (english) "Goal reached" else "Цель достигнута"
        english -> "kcal left"
        else -> "ккал осталось"
    }
    val colors = macroColors()
    val labels = if (english) listOf("Protein", "Fat", "Carbohydrates") else listOf("Белки", "Жиры", "Углеводы")
    val values = listOf(totals.protein, totals.fat, totals.carbohydrate)
    val targets = goal?.takeIf { it.hasMacroGoals }?.let { listOf(it.protein, it.fat, it.carbohydrate) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            Modifier.fillMaxWidth().testTag("calorie-summary"),
            shape = MaterialTheme.shapes.large,
            color = if (over) scheme.errorContainer else scheme.primaryContainer,
            contentColor = if (over) scheme.onErrorContainer else scheme.onPrimaryContainer,
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(amount, style = MaterialTheme.typography.headlineMedium)
                Text(calorieLabel, style = MaterialTheme.typography.titleMedium)
                if (target == null) {
                    Text(if (english) "No daily goal" else "Цель не задана")
                } else {
                    Text("${formatDecimal(totals.calories, english)} / ${formatDecimal(target, english)} $kcal")
                    LinearProgressIndicator(
                        progress = { if (reached) 1f else (totals.calories / target).coerceIn(0.0, 1.0).toFloat() },
                        modifier = Modifier.fillMaxWidth(),
                        color = if (over) scheme.error else scheme.primary,
                        trackColor = scheme.surfaceContainerHighest,
                    )
                }
            }
        }
        Text(if (english) "Protein, fat and carbs" else "Белки, жиры и углеводы",
            style = MaterialTheme.typography.titleMedium)
        Column(Modifier.testTag("macro-legend"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            labels.forEachIndexed { index, label ->
                Surface(
                    Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = scheme.surfaceContainerLow,
                ) {
                    Box(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                        MacroLegendRow(label, values[index], targets?.get(index), english, colors[index])
                    }
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun MacroLegendRow(name: String, value: Double, goal: Double?, english: Boolean, color: Color) {
    val grams = if (english) "g" else "г"
    val facts = buildAnnotatedString {
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(formatDecimal(value, english)) }
        withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) {
            if (goal != null) append(" / ${formatDecimal(goal, english)}")
            append(" $grams")
        }
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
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
            Text(when {
                amount == "0" -> if (english) "Goal reached" else "Цель достигнута"
                over -> if (english) "$amount g above goal" else "На $amount г выше цели"
                english -> "$amount g left"
                else -> "Осталось $amount г"
            }, Modifier.padding(start = 13.dp), style = MaterialTheme.typography.bodySmall,
                color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
