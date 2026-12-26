package com.niamniam.kbjy.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.niamniam.kbjy.DiaryAction
import com.niamniam.kbjy.DiarySheet
import com.niamniam.kbjy.data.CatalogInstallInfo
import com.niamniam.kbjy.formatDiaryDate
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun CatalogUpdateSection(
    english: Boolean,
    check: suspend () -> AvailableCatalog?,
    download: suspend (AvailableCatalog) -> Int,
    hasNetwork: () -> Boolean,
    builtInCount: Int? = null,
    installed: CatalogInstallInfo? = null,
    closeNotification: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    var available by remember { mutableStateOf<AvailableCatalog?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    fun label(ru: String, en: String) = if (english) en else ru
    val current = label("Каталог актуален", "The catalog is up to date")
    fun cancelPreview() {
        available = null
        error = null
        status = null
        closeNotification?.invoke()
    }
    fun runUpdate(operation: suspend () -> Unit) {
        if (busy) return
        error = null
        status = null
        if (!hasNetwork()) {
            error = label("Подключитесь к интернету и повторите попытку.", "Connect to the internet and try again.")
            return
        }
        busy = true
        scope.launch {
            try {
                operation()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: CatalogTrustException) {
                available = null
                error = label("Не удалось подтвердить подпись или версию каталога. Данные не изменены.",
                    "Could not verify the catalog signature or version. Nothing was changed.")
            } catch (changed: CatalogChangedException) {
                available = changed.preview
                status = if (available == null) current else label(
                    "Каталог изменился. Проверьте новый список перед скачиванием.",
                    "The catalog changed. Review the new list before downloading.")
            } catch (_: Exception) {
                error = label("Не удалось загрузить каталог. Проверьте интернет и повторите попытку.",
                    "Couldn't load the catalog. Check your connection and try again.")
            } finally {
                busy = false
            }
        }
    }

    val announce = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    @Composable fun Feedback() {
        if (busy) Text(label("Выполняется обновление каталога…", "Working on the catalog update…"), announce)
        status?.let { Text(it, announce) }
        error?.let { Text(it, announce, color = MaterialTheme.colorScheme.error) }
    }
    fun checkNow() = runUpdate {
        available = check()
        if (available == null) status = current
    }

    if (closeNotification != null) {
        LaunchedEffect(Unit) { checkNow() }
        if (available == null) DiarySheet(
            title = { Text(label("Обновление блюд", "Dish catalog updates")) },
            text = { Feedback() },
            onDismissRequest = closeNotification,
            dismissButton = {
                if (error != null) DiaryAction(onClick = ::checkNow, secondary = true) {
                    Text(label("Повторить", "Retry"))
                }
            },
            confirmButton = {
                DiaryAction(onClick = closeNotification) { Text(label("Закрыть", "Close")) }
            },
        )
    } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (builtInCount != null && installed != null) {
            val downloaded = installed.downloaded
            val total = builtInCount + downloaded
            Text(label("Всего блюд в каталоге: $total", "Total catalog items: $total"))
            Text(label("Встроено: $builtInCount · Загружено: $downloaded", "Built-in: $builtInCount · Downloaded: $downloaded"))
            val date = installed.lastAppliedAtMillis?.let {
                formatDiaryDate(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate(), english)
            }
            Text(if (date == null) label("Нет данных об обновлении", "No update information")
                else label("Последнее обновление: $date", "Last updated: $date"))
        }
        DiaryAction(enabled = !busy, onClick = ::checkNow) { Text(label("Проверить", "Check")) }
        if (available == null) Feedback()
    }
    available?.let { update ->
        DiarySheet(
            busy = busy,
            onDismissRequest = ::cancelPreview,
            title = { Text(label("Изменения в каталоге", "Catalog changes")) },
            text = {
                Feedback()
                CatalogPreview(update, english)
                Text(label("Скачаются все изменения из списка.", "All listed changes will be downloaded."),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            },
            dismissButton = {
                DiaryAction(enabled = !busy, secondary = true, onClick = ::cancelPreview) {
                    Text(label("Отмена", "Cancel"))
                }
            },
            confirmButton = {
                DiaryAction(enabled = !busy, onClick = {
                    runUpdate {
                        val added = download(update)
                        available = null
                        status = if (added == 0) current
                            else if (update.changedCount > 0) label("Добавлено или обновлено: $added", "Added or updated: $added")
                            else label("Добавлено блюд: $added", "Dishes added: $added")
                    }
                }) { Text(label("Скачать", "Download")) }
            },
        )
    }
}
