package com.niamniam.kbjy.scanner

import android.content.ActivityNotFoundException
import android.graphics.Bitmap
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
import androidx.activity.compose.LocalActivity
import androidx.activity.ComponentActivity
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.withResumed
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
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
import androidx.compose.runtime.LaunchedEffect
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
    PHOTO_TOO_LARGE,
    NO_CAMERA_APP,
    ACCESS_DENIED,
}

/**
 * Accepts a camera or gallery image and decodes it within the scanner memory budget.
 * The label flow keeps the original for cropping. Codes are read immediately.
 */
@Composable
internal fun CaptureScreen(
    onManualEntry: () -> Unit,
    modifier: Modifier = Modifier,
    onImageCaptured: ((Bitmap) -> Unit)? = null,
    english: Boolean = false,
    forBarcode: Boolean = false,
    onLabelCaptured: (() -> Unit)? = null,
    openImmediately: Boolean = false,
    onLiveCode: ((CodeSelection) -> Unit)? = null,
) {
    require((onImageCaptured == null) != (onLabelCaptured == null))
    var failure by rememberSaveable { mutableStateOf<CaptureFailure?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val photo = File(context.cacheDir, "camera/capture.jpg")
    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", photo)
    fun processPhoto(success: Boolean) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            var retained = false
            try {
                val ready = success && withContext(Dispatchers.IO) { photo.length() > 0 }
                if (ready && onLabelCaptured != null) {
                    onLabelCaptured()
                    retained = true
                } else {
                    val bitmap = if (ready) withContext(Dispatchers.IO) { decodePhoto(photo) } else null
                    if (bitmap == null) failure = CaptureFailure.NO_PHOTO
                    else checkNotNull(onImageCaptured)(bitmap)
                }
            } finally {
                if (!retained) withContext(Dispatchers.IO + NonCancellable) {
                    try { photo.delete() } finally { TemporaryFiles.release(photo) }
                }
            }
        }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) {
        processPhoto(it)
    }
    val activity = LocalActivity.current as ComponentActivity
    val gallery = remember(activity) { ViewModelProvider(activity)[GalleryImport::class.java] }
    val request = gallery.pending
    DisposableEffect(activity, gallery) {
        onDispose { if (!activity.isChangingConfigurations) gallery.discard() }
    }
    LaunchedEffect(request) {
        if (request == null) return@LaunchedEffect
        val result = request.copy.await()
        val ready = result == GalleryCopy.COPIED
        if (ready && onLabelCaptured != null) {
            activity.lifecycle.withResumed {
                if (gallery.pending === request) {
                    gallery.finish(request, retain = true)
                    onLabelCaptured()
                }
            }
        } else {
            var bitmap: Bitmap? = null
            try {
                if (ready) withContext(Dispatchers.IO) { bitmap = decodePhoto(request.file) }
                activity.lifecycle.withResumed {
                    if (gallery.pending === request) {
                        gallery.finish(request)
                        val image = bitmap
                        if (image == null) {
                            failure = if (result == GalleryCopy.TOO_LARGE) CaptureFailure.PHOTO_TOO_LARGE
                                else CaptureFailure.NO_PHOTO
                        } else {
                            bitmap = null
                            checkNotNull(onImageCaptured)(image)
                        }
                    }
                }
            } finally { bitmap?.recycle() }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { selected ->
        if (selected != null) {
            val resolver = context.applicationContext.contentResolver
            if (selected.scheme != "content" || !gallery.start(photo) { resolver.openInputStream(selected) }) {
                failure = CaptureFailure.NO_PHOTO
            }
        }
    }
    fun openCamera(onDenied: (() -> Unit)? = null) {
        if (!TemporaryFiles.acquire(photo)) return
        failure = null
        try {
            photo.parentFile?.mkdirs()
            if (photo.exists() && !photo.delete()) throw SecurityException()
            launcher.launch(uri)
        } catch (_: ActivityNotFoundException) {
            TemporaryFiles.release(photo)
            failure = CaptureFailure.NO_CAMERA_APP
        } catch (_: SecurityException) {
            TemporaryFiles.release(photo)
            failure = CaptureFailure.ACCESS_DENIED
            onDenied?.invoke()
        }
    }
    var live by rememberSaveable { mutableStateOf(false) }
    var systemRequested by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (!allowed) failure = CaptureFailure.ACCESS_DENIED
        else if (systemRequested) openCamera() else live = true
    }
    fun requestCamera(system: Boolean) {
        failure = null
        systemRequested = system
        permission.launch(android.Manifest.permission.CAMERA)
    }
    var launchPending by rememberSaveable { mutableStateOf(openImmediately) }
    fun systemCamera() {
        openCamera {
            if (context.checkSelfPermission(android.Manifest.permission.CAMERA) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestCamera(true)
            }
        }
    }
    if (request != null) {
        Column(modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (english) "Importing photo…" else "Загружаем фото…",
                Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            DiaryAction(onClick = { gallery.finish(request) }, secondary = true) {
                Text(if (english) "Cancel" else "Отменить")
            }
        }
        return
    }
    if (live) {
        LiveCamera(english, photo, onLiveCode?.let { receive ->
            { selection -> live = false; receive(selection) }
        }, onPhoto = {
            live = false
            processPhoto(true)
        }, exit = { error ->
            live = false
            if (error) failure = CaptureFailure.NO_PHOTO
        })
        return
    }
    LaunchedEffect(launchPending) {
        if (launchPending) {
            launchPending = false
            systemCamera()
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
            if (!forBarcode || onLiveCode != null) {
                DiaryAction(onClick = { requestCamera(false) }, secondary = true) {
                    Text(if (english) "Live camera" else "Камера в реальном времени")
                }
            }
            failure?.let {
                val message = when (it) {
                    CaptureFailure.NO_PHOTO -> if (english) "No photo was captured. Try again or enter the details manually."
                        else "Снимок не получен. Повторите попытку или введите данные вручную."
                    CaptureFailure.PHOTO_TOO_LARGE -> if (english) "Photo is too large. Choose a file up to $GALLERY_LIMIT_MIB MiB."
                        else "Фото слишком большое. Выберите файл до $GALLERY_LIMIT_MIB МиБ."
                    CaptureFailure.NO_CAMERA_APP -> if (english) "No camera app is available. Enter the details manually."
                        else "Приложение камеры недоступно. Введите данные вручную."
                    CaptureFailure.ACCESS_DENIED -> if (english) "Could not access the camera. Enter the details manually."
                        else "Не удалось получить доступ к камере. Введите данные вручную."
                }
                Text(message, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            DiaryAction(onClick = {
                failure = null
                try {
                    picker.launch(androidx.activity.result.PickVisualMediaRequest(
                        ActivityResultContracts.PickVisualMedia.ImageOnly,
                    ))
                } catch (_: ActivityNotFoundException) {
                    failure = CaptureFailure.NO_PHOTO
                } catch (_: SecurityException) {
                    failure = CaptureFailure.NO_PHOTO
                }
            }, secondary = true) {
                Text(if (english) "Choose photo" else "Выбрать фото")
            }
            DiaryAction(onClick = onManualEntry, secondary = true) {
                Text(if (english) "Enter manually" else "Ввести вручную")
            }
        }
        DiaryAction(onClick = ::systemCamera) {
            Text(if (english) "Open camera" else "Открыть камеру")
        }
    }
}
