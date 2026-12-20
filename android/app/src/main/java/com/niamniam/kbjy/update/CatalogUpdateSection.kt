package com.niamniam.kbjy.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import com.niamniam.kbjy.DiaryAction
import com.niamniam.kbjy.data.CatalogInstallInfo
import com.niamniam.kbjy.formatDiaryDate
import java.time.Instant
import java.time.ZoneId
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
) {
    val scope = rememberCoroutineScope()
    var available by remember { mutableStateOf<AvailableCatalog?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    fun label(ru: String, en: String) = if (english) en else ru
    fun runUpdate(operation: suspend () -> Unit) {
        if (busy) return
        error = null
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
            } catch (_: CatalogChangedException) {
                available = null
                error = label("Каталог изменился. Нажмите «Проверить» ещё раз.", "The catalog changed. Tap Check again.")
            } catch (_: Exception) {
                error = label("Не удалось загрузить каталог. Проверьте интернет и повторите попытку.",
                    "Couldn't load the catalog. Check your connection and try again.")
            } finally {
                busy = false
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label("Обновление блюд", "Dish catalog updates"), style = MaterialTheme.typography.titleLarge)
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
        DiaryAction(enabled = !busy, onClick = {
            status = null
            available = null
            runUpdate {
                available = check()
                if (available == null) status = label("Каталог актуален", "The catalog is up to date")
            }
        }) { Text(label("Проверить", "Check")) }
        available?.let { update ->
            if (update.changedCount > 0) Text(label("Исправлений: ${update.changedCount}", "Corrections: ${update.changedCount}"))
            Text(label("Новых блюд: ${update.newCount}", "New dishes: ${update.newCount}"))
            DiaryAction(enabled = !busy, onClick = {
                runUpdate {
                    val added = download(update)
                    available = null
                    status = if (added == 0) label("Каталог актуален", "The catalog is up to date")
                        else if (update.changedCount > 0) label("Добавлено или обновлено: $added", "Added or updated: $added")
                        else label("Добавлено блюд: $added", "Dishes added: $added")
                }
            }) { Text(label("Скачать", "Download")) }
        }
        if (busy) Text(label("Выполняется обновление каталога…", "Working on the catalog update…"),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        status?.let { Text(it, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        error?.let { Text(it, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = MaterialTheme.colorScheme.error) }
    }
}
