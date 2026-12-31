package com.niamniam.kbjy.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.niamniam.kbjy.R
import com.niamniam.kbjy.displayUnit
import com.niamniam.kbjy.formatDecimal

@Composable
internal fun CatalogPreview(update: AvailableCatalog, english: Boolean) {
    key(update) {
        val (new, corrected) = remember { update.changes.partition { it.before == null } }
        var showNew by remember { mutableStateOf(false) }
        var showCorrected by remember { mutableStateOf(false) }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            changeGroup(if (english) "New" else "Новые", new, english, showNew) { showNew = !showNew }
            changeGroup(if (english) "Corrected" else "Исправленные", corrected, english, showCorrected) {
                showCorrected = !showCorrected
            }
        }
    }
}

private fun LazyListScope.changeGroup(
    title: String, changes: List<CatalogChange>, english: Boolean, expanded: Boolean, toggle: () -> Unit,
) {
    if (changes.isEmpty()) return
    item(key = title) {
        TextButton(onClick = toggle, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(changes.size.toString(), style = MaterialTheme.typography.titleMedium)
            val action = if (expanded) {
                if (english) "Collapse" else "Свернуть"
            } else if (english) "Expand" else "Развернуть"
            Icon(painterResource(R.drawable.ic_nav_expand), action, Modifier.rotate(if (expanded) 180f else 0f))
        }
    }
    if (expanded) items(changes, key = { it.id }) { change -> ChangeCard(change, english) }
}

@Composable
private fun ChangeCard(change: CatalogChange, english: Boolean) {
    val old = change.before
    val food = change.after
    val name = if (old == null || old.name == food.name) food.name else "${old.name} → ${food.name}"
    val unit = displayUnit(food.unit, english)
    val grams = displayUnit("g", english)
    fun value(before: Double?, after: Double): String {
        if (before == null || before == after) return formatDecimal(after, english)
        val from = formatDecimal(before, english)
        val to = formatDecimal(after, english)
        if (from != to) return "$from → $to"
        // Do not hide a small correction behind two equal rounded numbers.
        val exact = "${before.toBigDecimal().toPlainString()} → ${after.toBigDecimal().toPlainString()}"
        return if (english) exact else exact.replace('.', ',')
    }
    val kcal = value(old?.caloriesPer100, food.caloriesPer100)
    val protein = value(old?.proteinPer100, food.proteinPer100)
    val fat = value(old?.fatPer100, food.fatPer100)
    val carbs = value(old?.carbohydratePer100, food.carbohydratePer100)
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(name, style = MaterialTheme.typography.titleMedium)
            if (change.oldCodes != change.newCodes) {
                val added = change.newCodes - change.oldCodes.toSet()
                val removed = change.oldCodes - change.newCodes.toSet()
                if (added.isNotEmpty()) Text((if (english) "Added codes · " else "Новые коды · ") + added.joinToString())
                if (removed.isNotEmpty()) Text((if (english) "Removed codes · " else "Снятые коды · ") + removed.joinToString())
                Text(if (english) "Personal barcode links take priority." else "Личные привязки имеют приоритет.")
            }
            Text(if (english) "$kcal kcal per 100 $unit" else "$kcal ккал на 100 $unit",
                color = MaterialTheme.colorScheme.primary)
            Text(if (english) "P $protein $grams · F $fat $grams · C $carbs $grams"
                else "Б $protein $grams · Ж $fat $grams · У $carbs $grams",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
