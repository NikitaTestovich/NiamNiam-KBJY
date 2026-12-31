package com.niamniam.kbjy.scanner

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.niamniam.kbjy.privacy.TemporaryFiles
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runInterruptible

// Keep the stream open across Activity recreation without retaining a screen or its callbacks.
internal class GalleryImport : ViewModel() {
    class Request(val file: File, val copy: Deferred<GalleryCopy>)

    var pending by mutableStateOf<Request?>(null)
        private set

    fun start(file: File, open: () -> InputStream?): Boolean {
        if (pending != null || !TemporaryFiles.acquire(file)) return false
        pending = Request(file, viewModelScope.async(Dispatchers.IO) {
            runInterruptible { copyGalleryPhoto(file, open = open) }
        })
        return true
    }

    // The label session takes over the file lock only after a successful copy.
    fun finish(request: Request, retain: Boolean = false) {
        if (pending !== request) return
        pending = null
        if (!retain) {
            request.copy.invokeOnCompletion {
                try { request.file.delete() } finally { TemporaryFiles.release(request.file) }
            }
            request.copy.cancel()
        }
    }

    fun discard() {
        pending?.let { finish(it) }
    }

    override fun onCleared() = discard()
}
