package com.niamniam.kbjy.privacy

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.niamniam.kbjy.BackButton
import com.niamniam.kbjy.DiaryAction
import com.niamniam.kbjy.formatDecimal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun sizeLabel(bytes: Long, english: Boolean): String {
    val units = if (english) listOf("B", "KB", "MB", "GB") else listOf("Б", "КБ", "МБ", "ГБ")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) { value /= 1024; unit++ }
    return "${formatDecimal(value, english)} ${units[unit]}"
}

@Composable
internal fun PrivacyScreen(english: Boolean, onBack: () -> Unit, cache: TemporaryFiles? = null) {
    val context = LocalContext.current
    val files = remember(context, cache) { cache ?: TemporaryFiles(context.cacheDir) }
    var usage by remember(files) { mutableStateOf<List<CacheUsage>>(emptyList()) }
    var result by remember(files) { mutableStateOf<CleanupResult?>(null) }
    var busy by remember(files) { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    fun tr(ru: String, en: String) = if (english) en else ru
    fun label(kind: CacheKind) = when (kind) {
        CacheKind.CAMERA -> tr("Снимки сканера", "Scanner photos")
        CacheKind.REPORTS -> tr("Копии отчётов", "Shared report copies")
        CacheKind.UPDATES -> tr("Установщики", "Installers")
    }
    LaunchedEffect(files) {
        usage = withContext(Dispatchers.IO) { files.inspect() }
        busy = false
    }
    fun clear(kinds: Set<CacheKind>) {
        if (busy) return
        busy = true
        result = null
        scope.launch {
            val (outcome, remaining) = withContext(Dispatchers.IO) { files.clear(kinds) to files.inspect() }
            usage = remaining
            result = outcome
            busy = false
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BackButton(english, onClick = onBack)
        Text(tr("Приватность и хранение", "Privacy and storage"), style = MaterialTheme.typography.headlineSmall)
        val total = sizeLabel(usage.sumOf { it.bytes }, english)
        Text(tr("Временные файлы · $total", "Temporary files · $total"),
            Modifier.testTag("cache-total"), style = MaterialTheme.typography.titleMedium)
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column {
                usage.forEachIndexed { index, item ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(label(item.kind), style = MaterialTheme.typography.titleSmall)
                            val size = sizeLabel(item.bytes, english)
                            val status = when {
                                item.errors > 0 -> tr(" · ошибка чтения", " · read error")
                                item.skipped > 0 -> tr(" · отложено ${item.skipped}", " · ${item.skipped} deferred")
                                else -> ""
                            }
                            Text(size + status, style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { clear(setOf(item.kind)) },
                            modifier = Modifier.testTag("clear-${item.kind}"), enabled = !busy && item.availableFiles > 0) {
                            Text(tr("Очистить", "Clear"))
                        }
                    }
                }
            }
        }
        DiaryAction(enabled = !busy && usage.any { it.availableFiles > 0 }, onClick = { clear(CacheKind.entries.toSet()) }) {
            Text(tr("Очистить доступные файлы", "Clear available files"))
        }
        result?.let {
            val size = sizeLabel(it.bytesFreed, english)
            val summary = tr("Освобождено $size · отложено ${it.skipped} · ошибок ${it.errors}",
                "Freed $size · ${it.skipped} deferred · ${it.errors} errors")
            Text(summary, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = if (it.errors == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
        }
        Text(tr("Снимок удаляется после обработки. Занятые файлы и файлы младше 24 часов остаются до следующей очистки.",
            "Photos are deleted after processing. Files still in use or less than 24 hours old are kept until a later cleanup."),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(tr("Ваши данные", "Your data"), style = MaterialTheme.typography.titleMedium)
        Text(tr("Дневник, профиль и избранное хранятся на устройстве. Очистка их не затрагивает. Сохранённые вами отчёты тоже останутся.",
            "Your diary, profile and favorites stay on this device. Cleanup leaves them and reports you saved intact."))
        Text(tr("Google ML Kit обрабатывает штрихкоды на устройстве. Снимки и результаты распознавания не отправляются Google. Модуль передаёт Google технические сведения об использовании и производительности.",
            "Google ML Kit scans barcodes on your device. It sends usage and performance metrics to Google, but no images or scan results."))
        Text(tr("Распознавание выполняется на устройстве. Вы сами выбираете, когда поделиться отчётом или отправить карточку на проверку в общий каталог.",
            "Scanning runs on the device. You choose when to share a report or submit a food for review in the shared catalog."))
    }
}
