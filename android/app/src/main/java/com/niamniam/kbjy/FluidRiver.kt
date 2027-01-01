package com.niamniam.kbjy

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private const val FOREST_WIDTH = 360f
private const val FOREST_HEIGHT = 150f
internal const val DEFAULT_WATER_GOAL_ML = 2000.0
private val waterFill = Color(0xFF087E99)

// The channel centerlines and widths match the base artwork from River-progress/forest.svg.
private val forestChannels = listOf(
    8f to "M0 89 C18 81 37 92 60 85 S94 82 116 77 S148 66 160 76 S177 94 201 99 S232 117 247 105 C258 94 239 64 257 49 S273 33 286 35 S319 35 335 28 S354 24 360 22",
    2.4f to "M29 87 C44 76 28 61 43 49 L53 39",
    3.5f to "M68 84 C84 72 83 49 100 44 S132 47 154 37 L179 34",
    3.2f to "M56 86 C65 95 58 106 79 110 S115 114 147 124",
    2.7f to "M192 97 C210 107 201 120 216 139",
    2.4f to "M257 49 C250 33 257 22 271 21 S281 18 285 12",
    3f to "M279 35 C303 46 291 62 307 78 S325 89 333 94",
)

@Composable
fun FluidRiver(consumedMl: Double, goalMl: Double?, english: Boolean, compact: Boolean = false, onAddWater: (() -> Unit)? = null, onToggle: (() -> Unit)? = null, expanded: Boolean = false) {
    val target = goalMl?.takeIf { it.isFinite() && it > 0 } ?: DEFAULT_WATER_GOAL_ML
    val amount = "${formatDecimal(consumedMl, english)} / ${formatDecimal(target, english)}"
    val label = if (english) "Fluid: $amount ml" else "Жидкость: $amount мл"
    if (compact) {
        Surface(
            color = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            shape = MaterialTheme.shapes.medium,
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val toggle = if (onToggle == null) Modifier else Modifier.clickable(
                    role = Role.Button, onClick = onToggle,
                    onClickLabel = if (expanded) (if (english) "Hide drinks" else "Скрыть напитки")
                        else (if (english) "Show drinks" else "Показать напитки"),
                )
                Row(Modifier.weight(1f).heightIn(min = 48.dp).then(toggle).testTag("fluid-details"),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        val arrow = if (onToggle == null) "" else if (expanded) " ▾" else " ›"
                        Text((if (english) "Fluid" else "Жидкость") + arrow, style = MaterialTheme.typography.titleSmall)
                        Text("$amount ${if (english) "ml" else "мл"}", style = MaterialTheme.typography.bodyMedium)
                        if (expanded) {
                            val gap = formatDecimal(kotlin.math.abs(target - consumedMl), english)
                            Text(when {
                                gap == "0" -> if (english) "Goal reached" else "Цель достигнута"
                                consumedMl > target -> if (english) "$gap ml over goal" else "Сверх цели $gap мл"
                                else -> if (english) "$gap ml left" else "Осталось $gap мл"
                            }, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Box(Modifier.width(if (expanded) 116.dp else 100.dp)) { RiverProgress(consumedMl, target) }
                }
                if (onAddWater != null) DiaryAddButton(if (english) "Add water" else "Добавить воду",
                    onAddWater, Modifier.testTag("quick-add-water"))
            }
        }
    } else {
        Column {
            Text(label)
            RiverProgress(consumedMl, target)
        }
    }
}

@Composable
private fun RiverProgress(consumedMl: Double, target: Double) {
    val progress = (consumedMl / target).coerceIn(0.0, 1.0).toFloat()
    val base = ImageBitmap.imageResource(R.drawable.forest_river_base)
    val channels = remember {
        forestChannels.map { (width, data) ->
            width to PathMeasure().apply { setPath(PathParser().parsePathString(data).toPath(), forceClosed = false) }
        }
    }
    val segments = remember(progress) {
        channels.map { (width, path) ->
            width to Path().apply { path.getSegment(0f, path.length * progress, this) }
        }
    }
    val marker = channels.first().second.let { it.getPosition(it.length * progress) }
        Canvas(
            Modifier.fillMaxWidth().aspectRatio(FOREST_WIDTH / FOREST_HEIGHT)
                .clip(MaterialTheme.shapes.medium)
                .semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f) },
        ) {
            drawImage(base, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
            if (progress > 0f) {
                scale(size.width / FOREST_WIDTH, pivot = Offset.Zero) {
                    for ((width, segment) in segments) {
                        drawPath(segment, waterFill, style = Stroke(width))
                    }
                    drawCircle(Color(0xFFFAF7E9), radius = 6f, center = marker)
                    drawCircle(Color(0xFF204F52), radius = 6f, center = marker, style = Stroke(1.5f))
                    drawCircle(waterFill, radius = 2.8f, center = marker)
                }
            }
        }
}
