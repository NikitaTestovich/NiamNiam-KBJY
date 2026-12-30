package com.niamniam.kbjy.scanner

import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.niamniam.kbjy.privacy.TemporaryFiles
import java.io.File

internal data class LabelFrame(val box: CropBox = CropBox.Full, val turns: Int = 0, val tilt: Double = 0.0, val quad: TableQuad? = null) {
    fun rotated() = LabelFrame(box.clockwise(), (turns + 1) % 4)

    fun values() = listOf(box.left, box.top, box.right, box.bottom, turns.toDouble(), tilt) +
        quad?.points.orEmpty().flatMap { listOf(it.x, it.y) }

    companion object {
        fun restore(values: List<Double>) = LabelFrame(
            CropBox(values[0], values[1], values[2], values[3]), values[4].toInt(), values.getOrElse(5) { 0.0 },
            if (values.size == 14) TableQuad(values.drop(6).chunked(2).map { TablePoint(it[0], it[1]) }) else null,
        )

        val saver = listSaver<LabelFrame, Double>(save = { it.values() }, restore = { restore(it) })
    }
}

// One session spans the form and the camera. Never save a bitmap in the activity bundle.
internal class LabelPhotoSession(val file: File) {
    var captured by mutableStateOf(false)
    var review by mutableStateOf<LabelFrame?>(null)
    var replacing by mutableStateOf(false)

    fun discard() {
        review = null
        if (!captured) return
        captured = false
        try { file.delete() } finally { TemporaryFiles.release(file) }
    }

    fun retake() {
        replacing = replacing || review != null
        discard()
    }
}

@Composable
internal fun rememberLabelPhotoSession(activity: Activity): LabelPhotoSession {
    val file = File(activity.cacheDir, "camera/capture.jpg")
    val session = rememberSaveable(saver = listSaver<LabelPhotoSession, Double>(
        save = {
            listOf(if (it.captured) 1.0 else 0.0, if (it.replacing) 1.0 else 0.0) +
                it.review?.values().orEmpty()
        },
        restore = { saved ->
            LabelPhotoSession(file).apply {
                captured = saved[0] == 1.0
                replacing = saved[1] == 1.0
                if (saved.size > 2) review = LabelFrame.restore(saved.drop(2))
            }
        },
    )) { LabelPhotoSession(file) }
    DisposableEffect(session) {
        if (session.captured) TemporaryFiles.acquire(file)
        onDispose {
            if (!activity.isChangingConfigurations) session.discard()
        }
    }
    return session
}
