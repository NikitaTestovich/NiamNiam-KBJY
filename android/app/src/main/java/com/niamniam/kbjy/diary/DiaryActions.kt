package com.niamniam.kbjy.diary

import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import com.niamniam.kbjy.R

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
