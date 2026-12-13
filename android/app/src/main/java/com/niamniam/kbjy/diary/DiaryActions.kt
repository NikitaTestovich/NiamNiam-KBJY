package com.niamniam.kbjy.diary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.niamniam.kbjy.R

@Composable
internal fun DiaryEntryActions(
    english: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    entryLabel: String,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp, androidx.compose.ui.Alignment.End)) {
        IconButton(onClick = onEdit, modifier = Modifier.semantics { stateDescription = entryLabel }) {
            Icon(
                painterResource(R.drawable.ic_edit_weight),
                contentDescription = if (english) "Edit" else "Изменить",
            )
        }
        DiaryDeleteButton(english, entryLabel, onDelete)
    }
}

@Composable
internal fun DiaryDeleteButton(english: Boolean, entryLabel: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.semantics { stateDescription = entryLabel }) {
        Icon(
            painterResource(R.drawable.ic_delete_weight),
            contentDescription = if (english) "Delete" else "Удалить",
            tint = MaterialTheme.colorScheme.error,
        )
    }
}
