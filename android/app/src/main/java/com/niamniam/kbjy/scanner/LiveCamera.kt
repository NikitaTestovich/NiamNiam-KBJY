package com.niamniam.kbjy.scanner

import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.niamniam.kbjy.DiaryAction
import com.niamniam.kbjy.privacy.TemporaryFiles
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor

internal fun keepSharperPhoto(photo: File, candidate: File) {
    val firstScore = scorePhoto(photo)
    val secondScore = scorePhoto(candidate)
    if (secondScore != null && (firstScore == null || secondScore > firstScore)) {
        candidate.renameTo(photo)
    }
}

private fun scorePhoto(file: File): Double? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, options)
    while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize.coerceAtLeast(1) > 1024) {
        options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
    }
    options.inJustDecodeBounds = false
    val bitmap = BitmapFactory.decodeFile(file.path, options) ?: return null
    return try {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        labelSharpness(pixels, bitmap.width, bitmap.height)
    } finally { bitmap.recycle() }
}

@Composable
internal fun LiveCamera(
    english: Boolean, photo: File, onCode: ((CodeSelection) -> Unit)?,
    onPhoto: () -> Unit, exit: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val main = ContextCompat.getMainExecutor(context)
    val controller = remember(context) { LifecycleCameraController(context) }
    val view = remember(context) { PreviewView(context).apply {
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        scaleType = PreviewView.ScaleType.FIT_CENTER
    } }
    val result by rememberUpdatedState(onCode)
    val leave by rememberUpdatedState(exit)
    val captured by rememberUpdatedState(onPhoto)
    var active by remember { mutableStateOf(true) }
    var ready by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var torch by remember { mutableStateOf(false) }
    fun close(error: Boolean) {
        if (!active) return
        active = false
        leave(error)
    }
    BackHandler { close(false) }
    DisposableEffect(controller, owner) {
        val worker = Executors.newSingleThreadExecutor()
        val scanner = if (onCode != null) BarcodeScanning.getClient() else null
        val gate = LiveReading()
        try {
            controller.setEnabledUseCases(CameraController.IMAGE_CAPTURE or
                (if (scanner == null) 0 else CameraController.IMAGE_ANALYSIS))
            controller.imageCaptureMode = ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
            view.controller = controller
            if (scanner != null) controller.setImageAnalysisAnalyzer(worker) { frame ->
                try {
                    val bitmap = frame.toBitmap()
                    val codes = try {
                        Tasks.await(scanner.process(InputImage.fromBitmap(bitmap, frame.imageInfo.rotationDegrees)))
                    } finally { bitmap.recycle() }
                    val selection = selectCode(codes.mapNotNull { code ->
                        code.rawValue?.let { DetectedCode(code.format, it) }
                    })
                    gate.next(selection, SystemClock.elapsedRealtime())?.let { hit ->
                        main.execute {
                            if (active && !saving) {
                                active = false
                                controller.clearImageAnalysisAnalyzer()
                                result?.invoke(hit)
                            }
                        }
                    }
                } catch (_: Exception) {
                    main.execute { if (!saving) close(true) }
                } finally { frame.close() }
            }
            controller.bindToLifecycle(owner)
            val init = controller.initializationFuture
            init.addListener({
                if (active) try {
                    init.get()
                    ready = controller.cameraInfo != null
                    if (!ready) close(true)
                } catch (_: Exception) { close(true) }
            }, main)
        } catch (_: Exception) { close(true) }
        onDispose {
            active = false
            controller.clearImageAnalysisAnalyzer()
            view.controller = null
            controller.unbind()
            worker.execute { scanner?.close() }
            worker.shutdown()
        }
    }

    fun shoot() {
        if (!active || saving || !TemporaryFiles.acquire(photo)) return
        saving = true
        fun finish(success: Boolean) {
            if (active && success) {
                active = false
                captured()
            } else {
                try { photo.delete() } finally { TemporaryFiles.release(photo) }
                close(true)
            }
        }
        fun take(target: File, done: (Boolean) -> Unit) {
            try {
                target.parentFile?.mkdirs()
                if (target.exists() && !target.delete()) return done(false)
                controller.takePicture(ImageCapture.OutputFileOptions.Builder(target).build(), main,
                    object : ImageCapture.OnImageSavedCallback {
                        override fun onImageSaved(output: ImageCapture.OutputFileResults) = done(true)
                        override fun onError(error: ImageCaptureException) = done(false)
                    })
            } catch (_: Exception) { done(false) }
        }
        take(photo) first@{ success ->
            if (!active || !success || onCode != null) return@first finish(success)
            val candidate = File(photo.parentFile, "candidate.jpg")
            if (!TemporaryFiles.acquire(candidate)) return@first finish(true)
            take(candidate) { saved ->
                Dispatchers.IO.asExecutor().execute {
                    try {
                        if (saved) keepSharperPhoto(photo, candidate)
                    } catch (_: Exception) {
                        // Keep the first JPEG if comparison fails.
                    } finally {
                        try { candidate.delete() } finally {
                            TemporaryFiles.release(candidate)
                            main.execute { finish(true) }
                        }
                    }
                }
            }
        }
    }
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(when {
            saving && onCode == null -> if (english) "Hold still while we compare two photos."
                else "Не двигайте камеру, пока сравниваем два снимка."
            onCode != null && english -> "Code · Hold steady. Tap to focus."
            onCode != null -> "Код · Держите камеру ровно. Коснитесь экрана для фокусировки."
            english -> "Label · Tap the numbers to focus, then take a photo."
            else -> "Этикетка · Коснитесь цифр для фокусировки и сделайте снимок."
        })
        AndroidView(factory = { view }, modifier = Modifier.fillMaxWidth().weight(1f))
        if (ready && controller.cameraInfo?.hasFlashUnit() == true) {
            DiaryAction(onClick = {
                torch = !torch
                controller.enableTorch(torch)
            }, secondary = true) {
                Text(if (english) (if (torch) "Turn off light" else "Turn on light")
                    else if (torch) "Выключить фонарик" else "Включить фонарик")
            }
        }
        DiaryAction(onClick = ::shoot, enabled = ready && !saving) {
            Text(if (english) "Take photo" else "Сделать снимок")
        }
        DiaryAction(onClick = { close(false) }, secondary = true) {
            Text(if (english) "Other ways to enter" else "Другие способы ввода")
        }
    }
}
