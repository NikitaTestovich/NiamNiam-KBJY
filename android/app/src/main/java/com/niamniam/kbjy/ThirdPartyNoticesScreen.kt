package com.niamniam.kbjy

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ListItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class NoticeDocument(val file: String, val title: String) {
    OVERVIEW("README.txt", "About the sources and components"),
    ODBL("ODbL-1.0.txt", "Open Database License 1.0"),
    DBCL("DbCL-1.0.txt", "Database Contents License 1.0"),
    APACHE("Apache-2.0.txt", "Apache License 2.0"),
    LEPTONICA("Leptonica-1.85.0.txt", "Leptonica 1.85.0"),
    JPEG("libjpeg-9f-README.txt", "libjpeg 9f"),
    PNG("libpng-1.6.48.txt", "libpng 1.6.48"),
    GOOGLE_SDK("Google-SDK-notices.txt", "Google SDK open-source notices");

    fun label(english: Boolean) = when {
        english -> title
        this == OVERVIEW -> "Об источниках и компонентах"
        this == GOOGLE_SDK -> "Лицензии компонентов Google SDK"
        else -> title
    }
}

private val noticeParagraphBreak = Regex("\\r?\\n[ \\t]*\\r?\\n")
private val noticeStructure = Regex("""^(?:[#*+"—–-]|\(?[\p{Alnum}]{1,4}[.)](?:\s|$)|https?://)|[ ]{3,}""")

private fun displayNoticeParagraph(paragraph: String): String {
    val lines = paragraph.lines()
    if (lines.size < 2) return paragraph
    val indent = lines.first().takeWhile { it == ' ' }.length
    // Keep headings, lists, and preformatted notices in their original layout.
    if (lines.any { '\t' in it || it.takeWhile { character -> character == ' ' }.length != indent } ||
        lines.drop(1).any { noticeStructure.containsMatchIn(it.trim()) } ||
        lines.dropLast(1).any { it.trim().let { line -> line.length < 42 || line.endsWith('-') } }
    ) return paragraph
    return lines.joinToString(" ") { it.trim() }
}

@Composable
internal fun ThirdPartyNoticesScreen(english: Boolean, onBack: () -> Unit) {
    var opened by rememberSaveable { mutableStateOf<NoticeDocument?>(null) }
    val document = opened
    BackHandler(enabled = document != null) { opened = null }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        BackButton(english, onClick = { if (document == null) onBack() else opened = null })
        val title = document?.label(english) ?: if (english) "Sources and licenses" else "Источники и лицензии"
        Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(vertical = 12.dp))

        if (document == null) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
                val groups = listOf(
                    (if (english) "Sources" else "Источники") to NoticeDocument.entries.take(3),
                    (if (english) "Libraries" else "Библиотеки") to NoticeDocument.entries.drop(3),
                )
                for ((heading, documents) in groups) {
                    item { Text(heading, style = MaterialTheme.typography.titleMedium) }
                    items(documents) { item ->
                        ListItem(
                            headlineContent = { Text(item.label(english)) },
                            trailingContent = { Icon(painterResource(R.drawable.ic_nav_next), contentDescription = null) },
                            modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { opened = item },
                        )
                    }
                }
            }
        } else {
            NoticeContents(document, english)
        }
    }
}

@Composable
private fun NoticeContents(document: NoticeDocument, english: Boolean) {
    val assets = LocalContext.current.assets
    val contents by produceState<Result<List<String>>?>(null, document, assets) {
        value = withContext(Dispatchers.IO) {
            try {
                val paragraphs = assets.open("licenses/${document.file}").bufferedReader().use { reader ->
                    noticeParagraphBreak.splitToSequence(reader.readText())
                        .filter(String::isNotBlank)
                        .map(::displayNoticeParagraph)
                        .toList()
                }
                if (paragraphs.isEmpty()) throw IOException("Empty notice")
                Result.success(paragraphs)
            } catch (error: IOException) {
                Result.failure(error)
            }
        }
    }
    val result = contents
    val paragraphs = result?.getOrNull()
    when {
        result == null -> Text(if (english) "Loading…" else "Загрузка…")
        paragraphs == null -> Text(
            if (english) "Could not open the notice." else "Не удалось открыть текст.",
            color = MaterialTheme.colorScheme.error,
        )
        else -> Surface(
            Modifier.fillMaxSize(),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(16.dp),
            ) {
                items(paragraphs) { paragraph -> Text(paragraph, style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}
