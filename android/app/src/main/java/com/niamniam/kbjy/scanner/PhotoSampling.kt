package com.niamniam.kbjy.scanner

// Keep an ARGB_8888 camera frame within 24 MiB before rotation and recognition.
internal fun photoSampleSize(width: Int, height: Int): Int? {
    if (width !in 1..32768 || height !in 1..32768) return null
    var sample = 1
    while (true) {
        val w = (width + sample - 1) / sample
        val h = (height + sample - 1) / sample
        if (w <= 4096 && h <= 4096 && w * h <= 6 * 1024 * 1024) return sample
        sample *= 2
    }
}
