package com.niamniam.kbjy

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp

private val displayedUnits = setOf("г", "мл", "кг", "см", "ккал", "%", "g", "ml", "kg", "cm", "kcal")

@Composable
internal fun DiaryField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    error: String? = null,
    compact: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    val suffix = label.substringAfterLast(", ", "").takeIf { it in displayedUnits }
    val border = when {
        error != null -> colors.error
        focused -> colors.primary
        else -> colors.outline
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        BasicTextField(
            value, onValueChange,
            modifier = modifier.fillMaxWidth().onFocusChanged { focused = it.hasFocus }.semantics(mergeDescendants = true) {
                if (error != null) error(error)
            },
            enabled = enabled, readOnly = readOnly, singleLine = true, keyboardOptions = keyboardOptions,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
            cursorBrush = SolidColor(colors.primary),
            decorationBox = { input ->
                Surface(
                    color = colors.surfaceContainerLow,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(if (focused) 2.dp else 1.dp, border),
                ) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = if (compact) 7.dp else 13.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(if (compact || suffix == null) label else label.substringBeforeLast(", "),
                                Modifier.clearAndSetSemantics { text = AnnotatedString(label) },
                                style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                            input()
                        }
                        if (!compact && suffix != null) Text(suffix, modifier = Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                        trailing?.invoke()
                    }
                }
            },
        )
        if (error != null) Text(error, Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall, color = colors.error)
    }
}

@Composable
internal fun DiaryChoice(
    label: String, selected: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true,
    showCheck: Boolean = false, onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier.selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick),
        color = if (selected) colors.primaryContainer else colors.surfaceContainerLow,
        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, if (selected) colors.primary else colors.outline),
    ) {
        Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically) {
            if (showCheck && selected) Text("✓", Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleMedium)
            Text(label, style = MaterialTheme.typography.labelLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

@Composable
internal fun DiaryAction(
    onClick: () -> Unit,
    enabled: Boolean = true,
    secondary: Boolean = false,
    destructive: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    val shape = MaterialTheme.shapes.medium
    val colors = MaterialTheme.colorScheme
    if (secondary) {
        OutlinedButton(onClick, modifier, enabled = enabled, shape = shape,
            colors = ButtonDefaults.outlinedButtonColors(containerColor = colors.surfaceContainerLow),
            border = BorderStroke(1.dp, if (enabled) colors.outline else colors.outlineVariant), content = content)
    } else {
        Button(onClick, modifier, enabled = enabled, shape = shape,
            colors = if (destructive) ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError)
                else ButtonDefaults.buttonColors(), content = content)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DiarySheet(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    text: @Composable () -> Unit = {},
    dismissButton: @Composable () -> Unit = {},
    busy: Boolean = false,
) {
    val canDismiss = rememberUpdatedState(!busy)
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true) {
        it != SheetValue.Hidden || canDismiss.value
    }
    ModalBottomSheet(
        onDismissRequest = { if (!busy) onDismissRequest() },
        sheetState = state,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.fillMaxWidth().testTag("diary-sheet").padding(start = 22.dp, end = 22.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ProvideTextStyle(MaterialTheme.typography.headlineSmall, title)
                text()
            }
            dismissButton()
            confirmButton()
        }
    }
}
