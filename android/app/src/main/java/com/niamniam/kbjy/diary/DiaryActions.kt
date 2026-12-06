package com.niamniam.kbjy.diary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.niamniam.kbjy.R

@Composable
internal fun DiaryEntryActions(
    english: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    showLabels: Boolean = false,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showLabels) {
            val edit = if (english) "Edit" else "Изменить"
            val delete = if (english) "Delete" else "Удалить"
            TextButton(onClick = onEdit, modifier = Modifier.weight(1f).semantics { contentDescription = edit }) {
                Text(edit)
            }
            TextButton(onClick = onDelete, modifier = Modifier.weight(1f).semantics { contentDescription = delete }) {
                Text(delete, color = MaterialTheme.colorScheme.error)
            }
            return@Row
        }
        IconButton(onClick = onEdit) {
            Icon(
                painterResource(R.drawable.ic_edit_weight),
                contentDescription = if (english) "Edit" else "Изменить",
            )
        }
        DiaryDeleteButton(english, onDelete)
    }
}

@Composable
internal fun DiaryDeleteButton(english: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            painterResource(R.drawable.ic_delete_weight),
            contentDescription = if (english) "Delete" else "Удалить",
            tint = MaterialTheme.colorScheme.error,
        )
    }
}
