package com.niamniam.kbjy

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.niamniam.kbjy.data.FavoriteKey
import com.niamniam.kbjy.data.Food
import com.niamniam.kbjy.data.StarterCatalog
import com.niamniam.kbjy.data.favoriteKey

internal class FavoriteControls(val keys: Set<FavoriteKey>, val toggle: (Food) -> Unit) {
    @Composable
    fun Star(food: Food, english: Boolean) {
        food.favoriteKey()?.let { FavoriteStar(food, it in keys, english, toggle) }
    }
}

@Composable
private fun FavoriteStar(food: Food, pinned: Boolean, english: Boolean, onToggle: (Food) -> Unit) {
    val title = StarterCatalog.displayName(food.name, english)
    val action = if (pinned) {
        if (english) "Remove from favorites" else "Убрать из избранного"
    } else if (english) "Add to favorites" else "В избранное"
    IconToggleButton(checked = pinned, onCheckedChange = { onToggle(food) }) {
        Icon(painterResource(if (pinned) R.drawable.ic_star else R.drawable.ic_star_outline), "$action · $title")
    }
}

internal enum class FoodCollection { FAVORITES, SAVED }

@Composable
internal fun CollectionChevron(expanded: Boolean, english: Boolean) {
    Icon(painterResource(R.drawable.ic_nav_expand), if (expanded) {
        if (english) "Collapse" else "Свернуть"
    } else if (english) "Expand" else "Развернуть", Modifier.rotate(if (expanded) 180f else 0f))
}

internal fun LazyListScope.favoriteFoodsSection(
    foods: List<Food>, english: Boolean, expanded: Boolean, onExpand: () -> Unit,
    onOpen: (Food) -> Unit, onMove: (FavoriteKey, Int) -> Unit, onRemove: (Food) -> Unit,
    saved: (@Composable () -> Unit)? = null,
) {
    if (foods.isEmpty() && saved == null) return
    item(key = "favorites-header") {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (foods.isNotEmpty()) TextButton(onClick = onExpand, modifier = Modifier.weight(1f)) {
                val label = if (english) "Favorites" else "Избранное"
                Icon(painterResource(R.drawable.ic_star), null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("$label (${foods.size})")
                CollectionChevron(expanded, english)
            }
            if (saved != null) Box(Modifier.weight(1f)) { saved() }
        }
    }
    if (!expanded) return
    itemsIndexed(foods, key = { _, food -> "favorite-${food.favoriteKey()}" }) { index, food ->
        val title = StarterCatalog.displayName(food.name, english)
        val key = requireNotNull(food.favoriteKey())
        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable(role = Role.Button) { onOpen(food) }.padding(12.dp)) {
                    Text(title, style = MaterialTheme.typography.bodyLarge)
                    val value = formatDecimal(food.caloriesPer100, english)
                    val unit = displayUnit(food.unit, english)
                    Text(if (english) "$value kcal per 100 $unit" else "$value ккал на 100 $unit",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (foods.size > 1) {
                    IconButton(enabled = index > 0, onClick = { onMove(key, -1) }) {
                        Icon(painterResource(R.drawable.ic_nav_expand), if (english) "Up · $title" else "Выше · $title",
                            Modifier.rotate(180f))
                    }
                    IconButton(enabled = index < foods.lastIndex, onClick = { onMove(key, 1) }) {
                        Icon(painterResource(R.drawable.ic_nav_expand), if (english) "Down · $title" else "Ниже · $title")
                    }
                }
                FavoriteStar(food, true, english, onRemove)
            }
        }
    }
}
