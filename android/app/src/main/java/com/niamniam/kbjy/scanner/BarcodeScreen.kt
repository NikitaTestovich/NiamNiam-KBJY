package com.niamniam.kbjy.scanner

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.niamniam.kbjy.BackButton
import com.niamniam.kbjy.DiaryAction
import com.niamniam.kbjy.DiarySheet
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

private val optionsSaver = listSaver<List<DetectedCode>, Any>(
    save = { options -> options.flatMap { listOf(it.format, it.value) } },
    restore = { values -> values.chunked(2).map { DetectedCode(it[0] as Int, it[1] as String) } },
)

@Composable
internal fun BarcodeScreen(
    english: Boolean,
    onBack: () -> Unit,
    onManual: () -> Unit,
    onCode: suspend (DetectedCode) -> Boolean,
) {
    val scope = rememberCoroutineScope()
    var options by rememberSaveable(stateSaver = optionsSaver) { mutableStateOf(emptyList<DetectedCode>()) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var informationalQr by rememberSaveable { mutableStateOf(false) }

    fun accept(code: DetectedCode) {
        options = emptyList()
        busy = true
        scope.launch(Dispatchers.Main.immediate) {
            try { informationalQr = !onCode(code) } finally { busy = false }
        }
    }

    Column {
        BackButton(english, onClick = onBack)
        if (failed) Text(if (english) "Code not recognized. Try again." else "Код не распознан. Попробуйте ещё раз.")
        if (informationalQr) Text(
            if (english) "QR code read. Scan the barcode to find the product."
            else "QR-код прочитан. Для поиска товара снимите штрихкод."
        )
        if (busy) Text(if (english) "Reading code…" else "Считываем код…")
        else CaptureScreen(english = english, forBarcode = true, onManualEntry = onManual,
            onLiveCode = { result ->
                failed = false
                informationalQr = false
                when (result) {
                    CodeSelection.Empty -> failed = true
                    is CodeSelection.Selected -> accept(result.code)
                    is CodeSelection.Choose -> options = result.options
                }
            },
            onImageCaptured = { bitmap ->
                failed = false
                informationalQr = false
                busy = true
                val scanner = BarcodeScanning.getClient()
                scanner.process(InputImage.fromBitmap(bitmap, 0))
                    .addOnCompleteListener { task ->
                        scope.launch(Dispatchers.Main.immediate, start = CoroutineStart.UNDISPATCHED) {
                            val result = try {
                                val codes = if (task.isSuccessful) task.result else emptyList()
                                val primary = codes.mapNotNull { code -> code.rawValue?.let { DetectedCode(code.format, it) } }
                                withContext(Dispatchers.Default) {
                                    selectCode(completeCodes(bitmap, primary, scanner.takeIf { task.isSuccessful }))
                                }
                            } finally {
                                scanner.close()
                                bitmap.recycle()
                            }
                            if (!isActive) return@launch
                            busy = false
                            when (result) {
                                CodeSelection.Empty -> failed = true
                                is CodeSelection.Selected -> accept(result.code)
                                is CodeSelection.Choose -> options = result.options
                            }
                        }
                    }
            })
    }
    if (options.isNotEmpty()) {
        DiarySheet(
            onDismissRequest = { options = emptyList() },
            title = { Text(if (english) "Choose a code" else "Выберите код") },
            text = {
                for (option in options) {
                    DiaryAction(secondary = true, onClick = { accept(option) }) {
                        Text(option.value)
                    }
                }
            },
            confirmButton = {
                DiaryAction(onClick = { options = emptyList() }) {
                    Text(if (english) "Scan again" else "Сканировать ещё раз")
                }
            },
        )
    }
}
