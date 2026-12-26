package com.niamniam.kbjy.scanner

import android.graphics.Bitmap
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
import androidx.compose.ui.geometry.Size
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
            runCatching { decodePhoto(file, frame.box, frame.turns, preview = true) }.getOrNull()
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
    var reading by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current.applicationContext
    if (reading) {
        Text(if (english) "Reading label…" else "Распознавание этикетки…", Modifier.padding(20.dp))
        LaunchedEffect(file, frame) {
            val result = try {
                withContext(Dispatchers.Default) {
                    val bitmap = checkNotNull(decodePhoto(file, frame.box, frame.turns))
                    try { LabelRecognizer.recognize(context, bitmap) } finally { bitmap.recycle() }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (result == null) onError() else onRead(frame, result)
        }
        return
    }
    LabelPreview(file, LabelFrame(turns = frame.turns), onError) { image ->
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
                CropOverlay(image, frame.box, english) { frame = frame.copy(box = it) }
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
                        DiaryAction(onClick = { frame = frame.copy(box = CropBox.Full) }, secondary = true) {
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
                DiaryAction(onClick = onRetake, secondary = true) {
                    Text(if (english) "Retake" else "Переснять")
                }
                DiaryAction(onClick = onManual, secondary = true) {
                    Text(if (english) "Enter manually" else "Ввести вручную")
                }
            }
            DiaryAction(onClick = { reading = true }) {
                Text(if (english) "Recognize" else "Распознать")
            }
        }
    }
}

@Composable
private fun CropOverlay(image: Bitmap, box: CropBox, english: Boolean, onChange: (CropBox) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(12.dp)) {
        val height = (maxWidth * (image.height.toFloat() / image.width)).coerceIn(100.dp, 316.dp)
        CropImage(image, box, english, height, onChange)
    }
}

@Composable
private fun CropImage(
    image: Bitmap,
    box: CropBox,
    english: Boolean,
    height: Dp,
    onChange: (CropBox) -> Unit,
) {
    val current by rememberUpdatedState(box)
    val update by rememberUpdatedState(onChange)
    var size by remember { mutableStateOf(IntSize.Zero) }
    val accent = MaterialTheme.colorScheme.primary
    Box(Modifier.fillMaxWidth().height(height).onSizeChanged { size = it }) {
        Image(image.asImageBitmap(), if (english) "Photo of label" else "Фото этикетки", Modifier.fillMaxSize())
        if (size.width == 0 || size.height == 0) return@Box
        val rect = previewRect(size.width, size.height, image.width, image.height)
        val left = (rect.left + box.left * rect.width).toFloat()
        val right = (rect.left + box.right * rect.width).toFloat()
        val top = (rect.top + box.top * rect.height).toFloat()
        val bottom = (rect.top + box.bottom * rect.height).toFloat()
        Canvas(Modifier.matchParentSize()) {
            val shade = Color.Black.copy(alpha = .52f)
            val x = rect.left.toFloat()
            val y = rect.top.toFloat()
            val w = rect.width.toFloat()
            val h = rect.height.toFloat()
            drawRect(shade, Offset(x, y), Size(w, top - y))
            drawRect(shade, Offset(x, bottom), Size(w, y + h - bottom))
            drawRect(shade, Offset(x, top), Size(left - x, bottom - top))
            drawRect(shade, Offset(right, top), Size(x + w - right, bottom - top))
            val bounds = Size(right - left, bottom - top)
            drawRect(Color.Black, Offset(left, top), bounds, style = Stroke(3.dp.toPx()))
            drawRect(Color.White, Offset(left, top), bounds, style = Stroke(2.dp.toPx()))
        }
        val names = if (english) listOf("Top left", "Top right", "Bottom left", "Bottom right")
            else listOf("Верхний левый угол", "Верхний правый угол", "Нижний левый угол", "Нижний правый угол")
        for (index in 0..3) {
            val start = index % 2 == 0
            val upper = index < 2
            val x = if (start) left else right
            val y = if (upper) top else bottom
            fun move(dx: Double, dy: Double, b: CropBox = current): Boolean {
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
                    stateDescription = "${((if (start) box.left else box.right) * 100).roundToInt()}%, " +
                        "${((if (upper) box.top else box.bottom) * 100).roundToInt()}%"
                    customActions = listOf(
                        CustomAccessibilityAction(if (english) "Left" else "Влево") { move(-.05, 0.0) },
                        CustomAccessibilityAction(if (english) "Right" else "Вправо") { move(.05, 0.0) },
                        CustomAccessibilityAction(if (english) "Up" else "Вверх") { move(0.0, -.05) },
                        CustomAccessibilityAction(if (english) "Down" else "Вниз") { move(0.0, .05) },
                    )
                }
                .pointerInput(rect, index) {
                    var origin = current
                    var distance = Offset.Zero
                    detectDragGestures(onDragStart = {
                        origin = current
                        distance = Offset.Zero
                    }) { change, delta ->
                        change.consume()
                        distance += delta
                        move(distance.x / rect.width, distance.y / rect.height, origin)
                    }
                }) {
                drawCircle(Color.Black, 10.dp.toPx())
                drawCircle(Color.White, 9.dp.toPx())
                drawCircle(accent, 6.dp.toPx())
            }
        }
    }
}
