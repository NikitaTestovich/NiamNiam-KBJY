package com.niamniam.kbjy

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.niamniam.kbjy.data.BarcodeChange
import com.niamniam.kbjy.data.DiaryDatabase
import com.niamniam.kbjy.data.Food
import com.niamniam.kbjy.data.StarterCatalog
import com.niamniam.kbjy.data.changeBarcode
import com.niamniam.kbjy.scanner.BarcodeScreen
import com.niamniam.kbjy.scanner.typedProductCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private enum class LinkStep { SCAN, TYPE, CONFIRM }

@Composable
internal fun BarcodePanel(database: DiaryDatabase, food: Food, english: Boolean) {
    val codes by remember(database, food.id) { database.diaryDao().observeBarcodes(food.id) }
        .collectAsState(initial = null)
    var step by rememberSaveable(food.id) { mutableStateOf<LinkStep?>(null) }
    var old by rememberSaveable(food.id) { mutableStateOf<String?>(null) }
    var next by rememberSaveable(food.id) { mutableStateOf<String?>(null) }
    fun begin(previous: String?, unlink: Boolean = false) {
        old = previous
        next = null
        step = if (unlink) LinkStep.CONFIRM else LinkStep.SCAN
    }
    fun confirm(value: String) {
        next = value
        step = LinkStep.CONFIRM
    }
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (english) "Barcodes" else "Штрихкоды", style = MaterialTheme.typography.titleMedium)
            if (codes?.isEmpty() == true) Text(if (english) "No linked codes" else "Нет привязанных кодов",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            codes.orEmpty().forEach { code ->
                Text(code, style = MaterialTheme.typography.bodyLarge)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { begin(code) }, modifier = Modifier.weight(1f)) {
                        Text(if (english) "Replace" else "Заменить")
                    }
                    TextButton(onClick = { begin(code, unlink = true) }, modifier = Modifier.weight(1f)) {
                        Text(if (english) "Unlink" else "Отвязать", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            DiaryAction(secondary = true, onClick = { begin(null) }) {
                Text(if (english) "Add barcode" else "Добавить штрихкод")
            }
        }
    }
    val cancel = { step = null }
    when (step) {
        LinkStep.SCAN -> Dialog(onDismissRequest = cancel,
            properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize()) {
                BarcodeScreen(english, onBack = cancel, onManual = { step = LinkStep.TYPE }, onCode = { code ->
                    if (!code.informationalQr) confirm(code.value)
                    !code.informationalQr
                })
            }
        }
        LinkStep.TYPE -> EnterBarcode(english, cancel, ::confirm)
        LinkStep.CONFIRM -> ChangeBarcodeSheet(database, food, old, next, english,
            onDismiss = cancel, onSaved = cancel)
        null -> Unit
    }
}

@Composable
private fun EnterBarcode(english: Boolean, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var invalid by rememberSaveable { mutableStateOf(false) }
    DiarySheet(onDismissRequest = onDismiss,
        title = { Text(if (english) "Enter barcode" else "Введите штрихкод") },
        text = {
            DiaryField(text, { text = it; invalid = false }, if (english) "8, 12 or 13 digits" else "8, 12 или 13 цифр",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                error = if (!invalid) null else if (english) "Check the number and its last digit."
                    else "Проверьте номер и контрольную цифру.")
        },
        confirmButton = {
            DiaryAction(onClick = {
                val code = typedProductCode(text)
                if (code == null) invalid = true else onConfirm(code.value)
            }) { Text(if (english) "Continue" else "Продолжить") }
        },
        dismissButton = { CancelLink(english, false, onDismiss) })
}

@Composable
internal fun LinkScannedFood(database: DiaryDatabase, code: String, english: Boolean,
                             hasDraft: Boolean, onLinked: (Food) -> Unit) {
    var picking by rememberSaveable(code) { mutableStateOf(false) }
    var target by rememberSaveable(code, stateSaver = selectedFoodSaver) { mutableStateOf<Food?>(null) }
    Text(if (english) "Scanned code: $code" else "Считан код $code", color = MaterialTheme.colorScheme.onSurfaceVariant)
    DiaryAction(secondary = true, onClick = { picking = true }) {
        Text(if (english) "Choose from My foods" else "Выбрать из моих блюд")
    }
    if (picking) {
        val products by remember(database) { database.diaryDao().observePersonalProducts() }.collectAsState(initial = null)
        var query by rememberSaveable { mutableStateOf("") }
        val matches = remember(products, query) {
            val search = StarterCatalog.Search(query)
            products.orEmpty().filter { search.matches(it.name) }
        }
        val cancel = { picking = false }
        DiarySheet(onDismissRequest = cancel,
            title = { Text(if (english) "Choose a product" else "Выберите продукт") },
            text = {
                DiaryField(query, { query = it }, if (english) "Search products" else "Поиск продукта")
                if (products?.isEmpty() == true) Text(if (english) "No saved products yet. Create one in the form."
                    else "Пока нет сохранённых продуктов. Создайте продукт в форме.")
                else if (products != null && matches.isEmpty()) Text(if (english) "No matches" else "Ничего не найдено")
                LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(matches, key = { it.id }) { item ->
                        Surface(onClick = { target = item; picking = false }, shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surface) {
                            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                Text(StarterCatalog.displayName(item.name, english))
                                val unit = displayUnit(item.unit, english)
                                val energy = formatDecimal(item.caloriesPer100, english)
                                Text(if (english) "$energy kcal per 100 $unit" else "$energy ккал на 100 $unit",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = { CancelLink(english, false, cancel) })
    }
    target?.let { food ->
        ChangeBarcodeSheet(database, food, null, code, english, hasDraft,
            onDismiss = { target = null }, onSaved = { target = null; onLinked(food) })
    }
}

@Composable
private fun CancelLink(english: Boolean, busy: Boolean, cancel: () -> Unit) {
    DiaryAction(secondary = true, enabled = !busy, onClick = cancel) { Text(if (english) "Cancel" else "Отмена") }
}

@Composable
private fun ChangeBarcodeSheet(
    database: DiaryDatabase, food: Food, old: String?, next: String?, english: Boolean,
    hasDraft: Boolean = false, onDismiss: () -> Unit, onSaved: () -> Unit,
) {
    var owner by rememberSaveable(stateSaver = selectedFoodSaver) { mutableStateOf<Food?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var stale by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val name = StarterCatalog.displayName(food.name, english)
    val action = when {
        owner != null -> if (english) "Transfer code" else "Перенести код"
        next == null -> if (english) "Unlink code" else "Отвязать код"
        old != null -> if (english) "Replace code" else "Заменить код"
        else -> if (english) "Link code" else "Привязать код"
    }
    DiarySheet(busy = busy, onDismissRequest = onDismiss,
        title = { Text(if (owner != null) {
            if (english) "This code is already linked" else "Код уже привязан"
        } else name) },
        text = {
            owner?.let {
                val from = StarterCatalog.displayName(it.name, english)
                Text(if (english) "Move this code from “$from” to “$name”?"
                    else "Перенести код от «$from» к «$name»?")
            }
            if (old != null) Text(if (english) "Remove $old" else "Отвязать $old")
            if (next != null) Text(if (english) "Link $next" else "Привязать $next")
            if (hasDraft) Text(if (english) "Linking will discard the unsaved form."
                else "После привязки введённые в форму данные будут потеряны.")
            Text(if (english) "Diary entries will stay unchanged." else "Записи в дневнике не изменятся.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { CancelLink(english, busy, onDismiss) },
        confirmButton = {
            DiaryAction(enabled = !busy && !stale, destructive = next == null, onClick = {
                busy = true
                error = null
                scope.launch(Dispatchers.Main.immediate) {
                    try {
                        when (val result = database.changeBarcode(food.id, old, next, owner?.id)) {
                            BarcodeChange.Saved -> onSaved()
                            BarcodeChange.AlreadyLinked -> if (old == null) onSaved() else
                                error = if (english) "Already linked to this product. The old code was kept."
                                    else "Код уже привязан к этому продукту. Старый код сохранён."
                            BarcodeChange.Stale -> {
                                stale = true
                                error = if (english) "The card or link changed. Cancel and scan again."
                                    else "Карточка или привязка изменилась. Отмените действие и повторите сканирование."
                            }
                            is BarcodeChange.Conflict -> owner = result.owner
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        error = if (english) "Could not save. Try again." else "Не удалось сохранить. Повторите попытку."
                    } finally {
                        busy = false
                    }
                }
            }) { Text(action) }
        })
}
