package com.niamniam.kbjy.scanner

internal class LiveReading {
    private var last = emptySet<DetectedCode>()
    private var time = 0L
    private var matches = 0
    private var delivered = false

    fun next(result: CodeSelection, now: Long): CodeSelection? {
        if (delivered) return null
        val codes = when (result) {
            CodeSelection.Empty -> emptySet()
            is CodeSelection.Selected -> setOf(result.code)
            is CodeSelection.Choose -> result.options.toSet()
        }
        matches = if (codes.isEmpty()) 0 else if (codes == last && now - time in 1..900) matches + 1 else 1
        last = codes
        time = now
        delivered = matches >= 3
        return result.takeIf { delivered }
    }
}
