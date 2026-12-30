package com.niamniam.kbjy.scanner

import android.graphics.Bitmap
import androidx.compose.material3.Slider
import androidx.compose.ui.graphics.graphicsLayer

import java.util.Locale
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.cos
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.onSizeChanged
import com.niamniam.kbjy.BackButton
import com.niamniam.kbjy.DiaryAction
import com.niamniam.kbjy.DiarySheet
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun LabelCaptureScreen(
    session: LabelPhotoSession,
    english: Boolean,
    onReturn: (ParsedLabel?, Boolean) -> Unit,
) {
    var retaking by rememberSaveable { mutableStateOf(session.replacing) }
    fun leave(failed: Boolean = false) {
        if (session.review == null || failed) session.discard()
        val clear = session.replacing || failed
        session.replacing = false
        onReturn(if (clear) ParsedLabel(null, null, null, null, null) else null, failed)
    }
    BackHandler { leave() }
    Column(Modifier.fillMaxSize()) {
        BackButton(english) { leave() }
        if (!session.captured) {
            CaptureScreen(
                english = english,
                openImmediately = retaking,
                onManualEntry = { leave() },
                onLabelCaptured = { session.captured = true },
            )
        } else {
            LabelCropScreen(
                session.file, session.review ?: LabelFrame(), english,
                onRead = { frame, label ->
                    session.review = frame
                    session.replacing = false
                    onReturn(label, false)
                },
                onRetake = {
                    session.retake()
                    retaking = true
                },
                onManual = { session.retake(); leave() },
                onError = { leave(failed = true) },
            )
        }
    }
}

@Composable
private fun LabelPreview(
    file: File,
    frame: LabelFrame,
    onError: () -> Unit,
    content: @Composable (Bitmap) -> Unit,
) {
    var preview by remember(file, frame) { mutableStateOf<Bitmap?>(null) }
    val error by rememberUpdatedState(onError)
    LaunchedEffect(file, frame) {
        val image = withContext(Dispatchers.IO) {
            runCatching { decodeFrame(file, frame, preview = true) }.getOrNull()
        }
        if (image == null) error() else preview = image
    }
    preview?.let { content(it) }
}

@Composable
internal fun LabelReviewPhoto(session: LabelPhotoSession, english: Boolean, onEdit: () -> Unit) {
    val frame = session.review ?: return
    LabelPreview(session.file, frame, onError = { session.discard() }) { image ->
        Image(
            image.asImageBitmap(), if (english) "Label detail" else "Фрагмент этикетки",
            Modifier.fillMaxWidth().heightIn(max = 220.dp),
        )
        DiaryAction(onClick = onEdit, secondary = true) {
            Text(if (english) "Adjust crop" else "Изменить область")
        }
    }
}

// Worker thread only. Keep the image alive through decoding and retain no code contents.
private fun Bitmap.hasReadableCode(): Boolean = try {
    val scanner = BarcodeScanning.getClient()
    try {
        Tasks.await(scanner.process(InputImage.fromBitmap(this, 0))).any { !it.rawValue.isNullOrBlank() }
    } finally { scanner.close() }
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    false
}

private fun codeHint(english: Boolean) = if (english)
    "A code was found, but the nutrition table was not read. Use Scan to look up a product, or select the nutrition table with its heading."
else
    "Найден код, но таблица питания не прочитана. Для поиска продукта выберите «Сканировать», а для КБЖУ выделите таблицу с заголовком."

@Composable
internal fun LabelCropScreen(
    file: File,
    initial: LabelFrame,
    english: Boolean,
    onRead: (LabelFrame, ParsedLabel) -> Unit,
    onRetake: () -> Unit,
    onManual: () -> Unit,
    onError: () -> Unit,
) {
    var frame by rememberSaveable(stateSaver = LabelFrame.saver) { mutableStateOf(initial) }
    var adjusting by rememberSaveable { mutableStateOf(initial.tilt != 0.0) }
    var reading by rememberSaveable { mutableStateOf(false) }
    var codeOnly by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current.applicationContext
    if (codeOnly) {
        DiarySheet(
            onDismissRequest = { codeOnly = false },
            title = { Text(if (english) "Check the selected area" else "Проверьте область снимка") },
            text = { Text(codeHint(english)) },
            confirmButton = {
                DiaryAction(onClick = { codeOnly = false }) {
                    Text(if (english) "Adjust crop" else "Изменить область")
                }
            },
            dismissButton = {
                DiaryAction(onClick = onRetake, secondary = true) {
                    Text(if (english) "Retake" else "Переснять")
                }
            },
        )
    }
    if (reading) {
        Text(if (english) "Reading label…" else "Распознавание этикетки…", Modifier.padding(20.dp))
        LaunchedEffect(file, frame) {
            val result = try {
                withContext(Dispatchers.Default) {
                    val bitmap = checkNotNull(decodeFrame(file, frame, preview = false))
                    try {
                        val label = LabelRecognizer.recognize(context, bitmap)
                        label to (label.hasNoNutrition() && bitmap.hasReadableCode())
                    } finally { bitmap.recycle() }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            when {
                result == null -> onError()
                result.second -> {
                    reading = false
                    codeOnly = true
                }
                else -> onRead(frame, result.first)
            }
        }
        return
    }
    val quad = frame.quad
    if (quad != null) {
        var preview by rememberSaveable { mutableStateOf(false) }
        fun back() {
            if (preview) preview = false else frame = frame.copy(quad = null)
        }
        BackHandler { back() }
        val source = if (preview) frame else frame.copy(quad = null)
        LabelPreview(file, source, onError) { image ->
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(if (english) "Correct perspective" else "Исправить перспективу",
                        style = MaterialTheme.typography.headlineSmall)
                    if (preview) {
                        Image(image.asImageBitmap(), if (english) "Corrected table" else "Исправленная таблица",
                            Modifier.fillMaxWidth().heightIn(max = 360.dp))
                        Text(if (english) "Check the heading, numbers and units before reading."
                            else "Перед распознаванием проверьте заголовок, цифры и единицы.")
                    } else {
                        Text(if (english) "Drag each handle to the matching corner of the table."
                            else "Совместите каждую точку с соответствующим углом таблицы.")
                        CropOverlay(image, CropBox.Full, english, quad, { frame = frame.copy(quad = it) }) {}
                    }
                    DiaryAction(onClick = ::back, secondary = true) {
                        Text(when {
                            preview && english -> "Edit corners"
                            preview -> "Изменить углы"
                            english -> "Return to rectangular crop"
                            else -> "Вернуться к прямоугольной рамке"
                        })
                    }
                }
                DiaryAction(onClick = { if (preview) reading = true else preview = true }) {
                    Text(when {
                        preview && english -> "Recognize"
                        preview -> "Распознать"
                        english -> "Preview correction"
                        else -> "Проверить выравнивание"
                    })
                }
            }
        }
        return
    }
    if (adjusting) {
        fun reset() {
            frame = frame.copy(tilt = 0.0)
            adjusting = false
        }
        BackHandler { reset() }
        LabelPreview(file, frame.copy(tilt = 0.0), onError) { image ->
            TiltEditor(image, frame.tilt, english, { frame = frame.copy(tilt = it) }, ::reset) { reading = true }
        }
        return
    }
    LabelPreview(file, LabelFrame(turns = frame.turns), onError) { image ->
        var searching by remember(image) { mutableStateOf(false) }
        var matched by remember(image) { mutableStateOf(false) }
        var previous by remember(image) { mutableStateOf<CropBox?>(null) }
        var notFound by remember(image) { mutableStateOf(false) }
        var foundCode by remember(image) { mutableStateOf(false) }
        if (searching) {
            LaunchedEffect(image) {
                val (suggestion, code) = try {
                    withContext(Dispatchers.Default) {
                        val box = LabelRecognizer.findTable(context, image)
                        box to (box == null && image.hasReadableCode())
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null to false
                }
                searching = false
                foundCode = code
                notFound = suggestion == null
                matched = suggestion == frame.box
                if (suggestion != null && suggestion != frame.box) {
                    previous = frame.box
                    frame = frame.copy(box = suggestion)
                }
            }
        }
        val warning by produceState<PhotoWarning?>(null, image) {
            value = withContext(Dispatchers.Default) { image.photoWarning() }
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (english) "Select the table" else "Выделите таблицу", style = MaterialTheme.typography.headlineSmall)
                Text(
                    if (english) "Drag the corners to include headings, numbers and units."
                    else "Потяните за углы рамки. Включите заголовок, цифры и единицы.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                CropOverlay(image, frame.box, english) {
                    searching = false
                    matched = false
                    notFound = false
                    frame = frame.copy(box = it)
                }
                val undo = previous
                DiaryAction(onClick = {
                    matched = false
                    notFound = false
                    if (undo == null) searching = true else {
                        frame = frame.copy(box = undo)
                        previous = null
                    }
                }, enabled = !searching, secondary = true) {
                    Text(when {
                        searching -> if (english) "Finding table…" else "Ищем таблицу…"
                        undo != null -> if (english) "Restore previous crop" else "Вернуть прежнюю рамку"
                        else -> if (english) "Find table" else "Найти таблицу"
                    })
                }
                if (notFound || matched || undo != null) {
                    Text(when {
                        matched && english -> "The current crop matches the suggestion. Check the heading and values."
                        matched -> "Рамка совпадает с предложенной. Проверьте заголовок и значения."
                        notFound && foundCode -> codeHint(english)
                        notFound && english -> "Could not isolate the table. Adjust the corners manually."
                        notFound -> "Не удалось выделить таблицу. Подвиньте углы рамки вручную."
                        english -> "Check that the heading and all values are inside the crop."
                        else -> "Проверьте, что заголовок и все значения внутри рамки."
                    }, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                warning?.let { problem ->
                    val hint = when (problem) {
                        PhotoWarning.DARK -> if (english) "Too dark. Try another photo with more light."
                            else "Снимок тёмный. Попробуйте переснять при хорошем освещении."
                        PhotoWarning.GLARE -> if (english) "The label looks washed out. Tilt the package to reduce glare."
                            else "Снимок засвечен. Наклоните упаковку и переснимите без бликов."
                        PhotoWarning.SOFT -> if (english) "The text may be blurry. Focus on the numbers and retake."
                            else "Текст может быть размыт. Наведите фокус на цифры и переснимите."
                    }
                    Text(hint, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium)
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val rotate: @Composable () -> Unit = {
                        DiaryAction(onClick = { frame = frame.rotated() }, secondary = true) {
                            Text(if (english) "Rotate 90°" else "Повернуть 90°")
                        }
                    }
                    val reset: @Composable () -> Unit = {
                        DiaryAction(onClick = {
                            searching = false
                            matched = false
                            notFound = false
                            previous = null
                            frame = frame.copy(box = CropBox.Full)
                        }, secondary = true) {
                            Text(if (english) "Full photo" else "Весь снимок")
                        }
                    }
                    if (maxWidth < 320.dp * LocalDensity.current.fontScale) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            rotate()
                            reset()
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.weight(1f)) { rotate() }
                            Box(Modifier.weight(1f)) { reset() }
                        }
                    }
                }
                DiaryAction(onClick = { frame = frame.copy(quad = TableQuad.Full) }, secondary = true) {
                    Text(if (english) "Correct perspective" else "Исправить перспективу")
                }
                DiaryAction(onClick = { adjusting = true }, secondary = true) {
                    Text(if (english) "Straighten rows" else "Выровнять строки")
                }
                DiaryAction(onClick = onRetake, secondary = true) {
                    Text(if (english) "Retake" else "Переснять")
                }
                DiaryAction(onClick = onManual, secondary = true) {
                    Text(if (english) "Enter manually" else "Ввести вручную")
                }
            }
            DiaryAction(onClick = { reading = true }, enabled = !searching) {
                Text(if (english) "Recognize" else "Распознать")
            }
        }
    }
}

@Composable
private fun CropOverlay(
    image: Bitmap, box: CropBox, english: Boolean,
    quad: TableQuad? = null, onQuad: (TableQuad) -> Unit = {}, onChange: (CropBox) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(12.dp)) {
        val height = (maxWidth * (image.height.toFloat() / image.width)).coerceIn(100.dp, 316.dp)
        CropImage(image, box, english, height, quad, onQuad, onChange)
    }
}

@Composable
private fun CropImage(
    image: Bitmap,
    box: CropBox,
    english: Boolean,
    height: Dp,
    quad: TableQuad?, onQuad: (TableQuad) -> Unit,
    onChange: (CropBox) -> Unit,
) {
    val currentQuad by rememberUpdatedState(quad)
    val updateQuad by rememberUpdatedState(onQuad)
    val current by rememberUpdatedState(box)
    val update by rememberUpdatedState(onChange)
    var size by remember { mutableStateOf(IntSize.Zero) }
    val accent = MaterialTheme.colorScheme.primary
    Box(Modifier.fillMaxWidth().height(height).onSizeChanged { size = it }) {
        Image(image.asImageBitmap(), if (english) "Photo of label" else "Фото этикетки", Modifier.fillMaxSize())
        if (size.width == 0 || size.height == 0) return@Box
        val rect = previewRect(size.width, size.height, image.width, image.height)
        val points = quad?.points ?: listOf(TablePoint(box.left, box.top), TablePoint(box.right, box.top),
            TablePoint(box.left, box.bottom), TablePoint(box.right, box.bottom))
        val corners = points.map { Offset((rect.left + it.x * rect.width).toFloat(), (rect.top + it.y * rect.height).toFloat()) }
        Canvas(Modifier.matchParentSize()) {
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(corners[0].x, corners[0].y)
                for (i in listOf(1, 3, 2)) lineTo(corners[i].x, corners[i].y)
                close()
            }
            val shade = androidx.compose.ui.graphics.Path().apply {
                fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
                addRect(androidx.compose.ui.geometry.Rect(rect.left.toFloat(), rect.top.toFloat(),
                    (rect.left + rect.width).toFloat(), (rect.top + rect.height).toFloat()))
                addPath(path)
            }
            drawPath(shade, Color.Black.copy(alpha = .52f))
            drawPath(path, Color.Black, style = Stroke(3.dp.toPx()))
            drawPath(path, Color.White, style = Stroke(2.dp.toPx()))
        }
        val names = if (english) listOf("Top left", "Top right", "Bottom left", "Bottom right")
            else listOf("Верхний левый угол", "Верхний правый угол", "Нижний левый угол", "Нижний правый угол")
        for (index in 0..3) {
            val start = index % 2 == 0
            val upper = index < 2
            val x = corners[index].x
            val y = corners[index].y
            fun move(dx: Double, dy: Double, b: CropBox = current, shape: TableQuad? = currentQuad): Boolean {
                if (shape != null) {
                    val moved = shape.move(index, dx, dy)
                    updateQuad(moved)
                    return moved != shape
                }
                val minW = (32.0 / image.width).coerceIn(.08, 1.0)
                val minH = (32.0 / image.height).coerceIn(.08, 1.0)
                val l = if (start) (b.left + dx).coerceIn(0.0, (b.right - minW).coerceAtLeast(0.0)) else b.left
                val r = if (start) b.right else (b.right + dx).coerceIn((b.left + minW).coerceAtMost(1.0), 1.0)
                val t = if (upper) (b.top + dy).coerceIn(0.0, (b.bottom - minH).coerceAtLeast(0.0)) else b.top
                val d = if (upper) b.bottom else (b.bottom + dy).coerceIn((b.top + minH).coerceAtMost(1.0), 1.0)
                update(CropBox(l, t, r, d))
                return true
            }
            Canvas(Modifier.offset { IntOffset(x.roundToInt() - 24.dp.roundToPx(), y.roundToInt() - 24.dp.roundToPx()) }
                .size(48.dp).testTag("crop-handle-$index")
                .semantics {
                    contentDescription = names[index]
                    stateDescription = "${(points[index].x * 100).roundToInt()}%, " +
                        "${(points[index].y * 100).roundToInt()}%"
                    customActions = listOf(
                        CustomAccessibilityAction(if (english) "Left" else "Влево") { move(-.05, 0.0) },
                        CustomAccessibilityAction(if (english) "Right" else "Вправо") { move(.05, 0.0) },
                        CustomAccessibilityAction(if (english) "Up" else "Вверх") { move(0.0, -.05) },
                        CustomAccessibilityAction(if (english) "Down" else "Вниз") { move(0.0, .05) },
                    )
                }
                .pointerInput(rect, index) {
                    var originalQuad = currentQuad
                    var origin = current
                    var distance = Offset.Zero
                    detectDragGestures(onDragStart = {
                        originalQuad = currentQuad
                        origin = current
                        distance = Offset.Zero
                    }) { change, delta ->
                        change.consume()
                        distance += delta
                        move(distance.x / rect.width, distance.y / rect.height, origin, originalQuad)
                    }
                }) {
                drawCircle(Color.Black, 10.dp.toPx())
                drawCircle(Color.White, 9.dp.toPx())
                drawCircle(accent, 6.dp.toPx())
            }
        }
    }
}

private fun decodeFrame(file: File, frame: LabelFrame, preview: Boolean): Bitmap? {
    val source = decodePhoto(file, frame.box, frame.turns, preview) ?: return null
    frame.quad?.let { quad ->
        if (quad == TableQuad.Full) return source
        return try { source.rectifyTable(quad) } finally { source.recycle() }
    }
    if (frame.tilt == 0.0) return source
    return try { source.straightenLabel(frame.tilt) } finally { source.recycle() }
}

@Composable
private fun TiltEditor(
    image: Bitmap, tilt: Double, english: Boolean, change: (Double) -> Unit,
    reset: () -> Unit, recognize: () -> Unit,
) {
    val suggestion by produceState<Double?>(null, image) {
        value = withContext(Dispatchers.Default) { image.detectLabelTilt() }
    }
    val angle = String.format(if (english) Locale.US else Locale.forLanguageTag("ru"), "%.2f°", 0.0 - tilt)
    val ratio = image.width.toFloat() / image.height
    val radians = Math.toRadians(abs(tilt))
    val fit = (1 / (cos(radians) + sin(radians) * maxOf(ratio, 1 / ratio))).toFloat()
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (english) "Straighten rows" else "Выровнять строки", style = MaterialTheme.typography.headlineSmall)
            Image(image.asImageBitmap(), if (english) "Table preview" else "Предпросмотр таблицы",
                Modifier.fillMaxWidth().heightIn(max = 300.dp).graphicsLayer {
                    rotationZ = -tilt.toFloat()
                    scaleX = fit
                    scaleY = fit
                })
            val label = if (english) "Rotation" else "Поворот"
            Text("$label $angle")
            Slider(value = -tilt.toFloat(), onValueChange = { change((-it * 4).roundToInt() / 4.0) },
                valueRange = -10f..10f, steps = 79,
                modifier = Modifier.semantics { contentDescription = label; stateDescription = angle })
            suggestion?.let {
                if (it != 0.0) {
                    DiaryAction(onClick = { change(it) }, secondary = true) {
                        Text(if (english) "Use suggested angle" else "Применить предложенный угол")
                    }
                } else {
                    Text(if (english) "No clear tilt detected. Adjust manually if needed."
                        else "Явный наклон не найден. При необходимости подберите угол вручную.")
                }
            }
            DiaryAction(onClick = reset, secondary = true) {
                Text(if (english) "Reset angle and edit crop" else "Сбросить угол и изменить рамку")
            }
        }
        DiaryAction(onClick = recognize) {
            Text(if (english) "Recognize" else "Распознать")
        }
    }
}
