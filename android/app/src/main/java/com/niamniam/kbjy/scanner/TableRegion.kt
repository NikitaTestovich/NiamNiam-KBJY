package com.niamniam.kbjy.scanner

import com.googlecode.tesseract.android.TessBaseAPI

internal data class TableLine(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int)

private val markers = listOf(
    Regex("пищев|nutrition|ценност"),
    Regex("ккал|кдж|энергетич|calories|kcal|energy"),
    Regex("белк|protein"), Regex("""жир|\bfat\b"""), Regex("углевод|carbohydrat|carbs"),
)
private val amount = Regex("""\d[.,\d]*\s*(?:г|g|мл|ml|%|kcal|ккал)(?!\p{L})""")
private val foodHeading = Regex("""пищевая\s+ценность""", RegexOption.IGNORE_CASE)
private val energyHeading = Regex("""энергетическая\s+ценность""", RegexOption.IGNORE_CASE)

// Sparse OCR can split a paragraph horizontally and drop every amount. The two
// titles and the unit locate a possible crop only. No numbers are inferred here.
private fun paragraphRegion(height: Int, anchors: List<TableLine>, unit: Int): CropBox? {
    val food = anchors.singleOrNull { foodHeading.containsMatchIn(it.text) } ?: return null
    val energy = anchors.singleOrNull { energyHeading.containsMatchIn(it.text) } ?: return null
    val kj = anchors.singleOrNull { it.text.trim().equals("кДж", ignoreCase = true) } ?: return null
    if (energy.top <= food.top || energy.top - food.bottom > unit ||
        kj.bottom <= energy.top || kj.top >= energy.bottom || kj.left < energy.left) return null
    return CropBox(0.0, maxOf(0, food.top - 2 * unit).toDouble() / height,
        1.0, minOf(height, maxOf(energy.bottom, kj.bottom) + 2 * unit).toDouble() / height)
}

private val energyFragment = Regex("""\)?\s*:\s*\d{2,4}\s*кдж""", RegexOption.IGNORE_CASE)
private val gramFragment = Regex("""[-–—]\s*\d{1,2}(?:[.,]\d{1,2})?\s*,\s*""")

// Only suggest a crop. Sparse OCR may drop the decimal point and the nutrient name.
private fun fragmentRegion(height: Int, lines: List<TableLine>, energy: TableLine): CropBox? {
    if (!energyFragment.matches(energy.text.trim())) return null
    val unit = energy.bottom - energy.top
    if (unit <= 0 || lines.none {
            it.bottom in (energy.top - unit)..energy.top && it.top >= energy.top - 2 * unit &&
                it.right > energy.left && it.left < energy.right && gramFragment.matches(it.text.trim())
        }) return null
    return CropBox(0.0, maxOf(0, energy.top - 4 * unit).toDouble() / height,
        1.0, minOf(height, energy.bottom + 3 * unit).toDouble() / height)
}

// Work in the oriented preview coordinates, just like the draggable handles.
internal fun tableRegion(width: Int, height: Int, lines: List<TableLine>): CropBox? {
    if (lines.any { hasAminoTable(it.text) }) {
        val panel = nutritionBesideAmino(width, height, lines) ?: return null
        return CropBox(panel.left.toDouble() / width, panel.top.toDouble() / height,
            panel.right.toDouble() / width, panel.bottom.toDouble() / height)
    }
    val evidence = mutableSetOf<Int>()
    val headingLine = lines.singleOrNull { it.text.contains("nutrition facts", ignoreCase = true) }
    val anchors = lines.filter { line ->
        if (headingLine != null && line.bottom < headingLine.top) return@filter false
        val text = line.text.lowercase()
        val words = markers.indices.filter { markers[it].containsMatchIn(text) }
        evidence.addAll(words)
        val heading = LabelParser.hasBasisHeader(text)
        if (heading) evidence += markers.size
        heading || words.isNotEmpty()
    }.sortedBy { it.top }
    if (evidence.size < 2) return anchors.singleOrNull()?.let { fragmentRegion(height, lines, it) }
    if (evidence.none { it in 1..4 }) return null
    val sizes = anchors.map { it.bottom - it.top }.sorted()
    val unit = sizes[sizes.size / 2].coerceAtLeast(1)
    if (anchors.zipWithNext().any { (a, b) -> b.top - a.bottom > 7 * unit }) return null
    val top = anchors.first().top
    val bottom = anchors.maxOf { it.bottom }
    // Tall multi-column tables can lose their entire values column in sparse OCR.
    if (bottom - top > height * 0.65 && evidence.size >= 3) return CropBox.Full
    val nearby = lines.filter {
        it.bottom >= top - unit && it.top <= bottom + 2 * unit && amount.containsMatchIn(it.text.lowercase())
    }
    val region = anchors + nearby
    if (nearby.isEmpty() && evidence.size < 3) {
        return if (anchors.size == 3) paragraphRegion(height, anchors, unit) else null
    }
    val left = region.minOf { it.left }
    val right = region.maxOf { it.right }
    // A compact paragraph may wrap across the entire package before the first legible nutrient.
    if (bottom - top <= 2 * unit && right - left > width * 0.55) {
        return CropBox(0.0, maxOf(0, top - 3 * unit).toDouble() / height,
            1.0, minOf(height, bottom + 2 * unit).toDouble() / height)
    }
    val pad = maxOf(2 * unit, width / 25)
    val up = if (0 in evidence || markers.size in evidence) unit else 4 * unit
    val down = if (1 in evidence || evidence.containsAll(listOf(2, 3, 4))) 2 * unit else 5 * unit
    val x0 = (left - pad).coerceAtLeast(0)
    val y0 = (region.minOf { it.top } - up).coerceAtLeast(0)
    val x1 = (right + if (nearby.isEmpty()) 2 * pad else pad).coerceAtMost(width)
    val y1 = (region.maxOf { it.bottom } + down).coerceAtMost(height)
    // On a close-up the narrow strips outside the detected rows can contain the basis or a value column.
    if (x1 - x0 >= width * 0.8 && y1 - y0 >= height * 0.8) return CropBox.Full
    return CropBox(x0.toDouble() / width, y0.toDouble() / height, x1.toDouble() / width, y1.toDouble() / height)
}

// A close-up of running text may wrap the basis to the left of the detected nutrient names.
internal fun keepStripHeading(width: Int, height: Int, box: CropBox, firstReading: String): CropBox {
    if (width < 4 * height || box.top != 0.0 || box.bottom != 1.0 || box.right - box.left < 0.75) return box
    return if (LabelParser.singleBasis(firstReading) != null) CropBox.Full else box
}

internal fun readTableLines(api: TessBaseAPI, level: Int = TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE): List<TableLine> {
    val iterator = api.resultIterator ?: return emptyList()
    val lines = mutableListOf<TableLine>()
    try {
        iterator.begin()
        do {
            val text = iterator.getUTF8Text(level).orEmpty()
            val rect = iterator.getBoundingRect(level)
            if (text.isNotBlank() && !rect.isEmpty) {
                lines += TableLine(text, rect.left, rect.top, rect.right, rect.bottom)
            }
        } while (lines.size < 250 && iterator.next(level))
        return lines
    } finally {
        iterator.delete()
    }
}
