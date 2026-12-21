package com.niamniam.kbjy.scanner

import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import com.niamniam.kbjy.DiaryAction
import com.niamniam.kbjy.privacy.TemporaryFiles
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

private enum class CaptureFailure {
    NO_PHOTO,
    NO_CAMERA_APP,
    ACCESS_DENIED,
}

/**
 * Captures a camera image and decodes it within the scanner memory budget.
 * The caller owns recognition and must handle its result.
 */
@Composable
fun CaptureScreen(
    onImageCaptured: (Bitmap) -> Unit,
    onManualEntry: () -> Unit,
    modifier: Modifier = Modifier,
    english: Boolean = false,
    forBarcode: Boolean = false,
) {
    var failure by rememberSaveable { mutableStateOf<CaptureFailure?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val photo = File(context.cacheDir, "camera/capture.jpg")
    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", photo)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val bitmap = withContext(Dispatchers.IO + NonCancellable) {
                try {
                    if (success) decodePhoto(photo) else null
                } finally {
                    try { photo.delete() } finally { TemporaryFiles.release(photo) }
                }
            }
            if (bitmap == null) {
                failure = CaptureFailure.NO_PHOTO
            } else {
                onImageCaptured(bitmap)
            }
        }
    }
    Column(
        modifier = modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                if (forBarcode) {
                    if (english) "Scan a barcode or QR code" else "Сканировать штрихкод или QR-код"
                } else if (english) "Read nutrition label" else "Считать этикетку",
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                if (forBarcode) {
                    if (english) "Keep the whole code in the frame and move closer if needed."
                    else "Поместите код целиком в кадр. Поднесите упаковку ближе, если код мелкий."
                } else {
                    if (english) "Include the table headings, numbers and units. Review the results before saving."
                    else "Захватите заголовок таблицы, значения и единицы. Проверьте результат перед сохранением."
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            failure?.let {
                val message = when (it) {
                    CaptureFailure.NO_PHOTO -> if (english) "No photo was captured. Try again or enter the details manually."
                        else "Снимок не получен. Повторите попытку или введите данные вручную."
                    CaptureFailure.NO_CAMERA_APP -> if (english) "No camera app is available. Enter the details manually."
                        else "Приложение камеры недоступно. Введите данные вручную."
                    CaptureFailure.ACCESS_DENIED -> if (english) "Could not access the camera. Enter the details manually."
                        else "Не удалось получить доступ к камере. Введите данные вручную."
                }
                Text(message, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            DiaryAction(onClick = onManualEntry, secondary = true) {
                Text(if (english) "Enter manually" else "Ввести вручную")
            }
        }
        DiaryAction(onClick = {
            if (!TemporaryFiles.acquire(photo)) return@DiaryAction
            failure = null
            try {
                photo.parentFile?.mkdirs()
                launcher.launch(uri)
            } catch (_: ActivityNotFoundException) {
                TemporaryFiles.release(photo)
                failure = CaptureFailure.NO_CAMERA_APP
            } catch (_: SecurityException) {
                TemporaryFiles.release(photo)
                failure = CaptureFailure.ACCESS_DENIED
            }
        }) {
            Text(if (english) "Open camera" else "Открыть камеру")
        }
    }
}

internal fun decodePhoto(file: File): Bitmap? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, options)
    options.inSampleSize = photoSampleSize(options.outWidth, options.outHeight) ?: return null
    options.inJustDecodeBounds = false
    options.inPreferredConfig = Bitmap.Config.ARGB_8888
    val original = BitmapFactory.decodeFile(file.absolutePath, options) ?: return null
    val orientation = runCatching {
        ExifInterface(file.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.postRotate(90f); matrix.postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.postRotate(270f); matrix.postScale(-1f, 1f) }
        else -> return original
    }
    val rotated = Bitmap.createBitmap(original, 0, 0, original.width, original.height, matrix, true)
    if (rotated !== original) original.recycle()
    return rotated
}
