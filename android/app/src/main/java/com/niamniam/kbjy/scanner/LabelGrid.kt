package com.niamniam.kbjy.scanner

internal data class LabelGrid(val rows: List<IntRange>, val names: IntRange, val values: IntRange)

// Detect long bright dividers on a dark background. Refuse more than one value column.
internal fun lightGrid(width: Int, height: Int, gray: ByteArray): LabelGrid? {
    if (width < height || height < 96) return null
    val gap = maxOf(3, width * 12 / 1000)
    fun rules(horizontal: Boolean): List<IntRange> {
        val length = if (horizontal) width else height
        val across = if (horizontal) height else width
        val stride = if (horizontal) width else 1
        val step = if (horizontal) 1 else width
        val lines = mutableListOf<IntRange>()
        for (i in gap until across - gap) {
            var votes = 0
            var at = i * stride
            repeat(length) {
                val tone = gray[at].toInt() and 255
                val side = maxOf(gray[at - gap * stride].toInt() and 255, gray[at + gap * stride].toInt() and 255)
                if (tone > side + 13) votes++
                at += step
            }
            if (votes < length * .45) continue
            val last = lines.lastOrNull()
            if (last == null || i - last.last > gap / 2) lines.add(i..i)
            else lines[lines.lastIndex] = last.first..i
        }
        return lines
    }
    val horizontal = rules(true)
    if (horizontal.size !in 5..10) return null
    val vertical = rules(false)
    if (vertical.size != 3) return null
    val pad = gap / 2
    fun spaces(lines: List<IntRange>) = lines.zipWithNext { a, b -> a.last + pad + 1 until b.first - pad }
    val columns = spaces(vertical)
    val rows = spaces(horizontal).toMutableList()
    val lastStart = horizontal.last().last + pad + 1
    if (height - lastStart > gap * 3) rows.add(lastStart until height - gap * 2)
    if ((columns + rows).any { it.last - it.first < gap }) return null
    return LabelGrid(rows, columns[0], columns[1])
}
