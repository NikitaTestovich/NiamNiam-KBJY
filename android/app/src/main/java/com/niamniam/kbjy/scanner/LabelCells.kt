package com.niamniam.kbjy.scanner

import kotlin.math.abs

private const val amount = """(\d{1,4}(?:[.,]\d{1,2})?)"""
private val grams = Regex("""$amount[ \t]*г""")
private val energyPair = Regex(
    """(?<![\p{L}\d.,])$amount\s*кдж[\s./(]*(?:калорийность\)?[\s:(]*)?$amount\s*ккал(?![\p{L}\d])"""
)
private val caloriesFirst = Regex(
    """(?:(?:энергия|энергетическая\s+ценность|калорийность)\s*[:–-]?\s*)?""" +
        """$amount\s*ккал(?:\s+|\s*/\s*|\s*\(\s*)$amount\s*кдж\s*\)?"""
)
private val macroTitle = Regex("""(?<!\p{L})(белки|жиры|углеводы)(?!\p{L})""")
private val otherBasis = Regex("""порци|ломтик|serving|slice|100\s*(мл|ml|g)(?!\p{L})""")
private val subtype = Regex("""сахар|насыщенн""")
private val note = Regex("""\s*[-—–]*\s*\([^()\d]*(?:сахар|насыщенн)[^()\d]*\)\s*""")
private val limit = Regex("""<\s*$amount\s*г""")
private val secondaryHeading = Regex("""насыщенн|сахар|из\s+(?:них|которых)|в\s+том\s+числе""")
private val incompatibleDetail = mapOf(
    "жиры" to Regex("сахар"),
    "углеводы" to Regex("насыщенн"),
    "белки" to subtype,
)

private fun String.number() = replace(',', '.').toDouble()

private fun energyValue(text: String): Double? {
    if (text.indexOf("ккал") != text.lastIndexOf("ккал")) return null
    if (text.indexOf("кдж") != text.lastIndexOf("кдж")) return null
    val (kj, kcal) = energyPair.find(text)?.let { it.groupValues[1] to it.groupValues[2] }
        ?: caloriesFirst.matchEntire(text)?.let { it.groupValues[2] to it.groupValues[1] }
        ?: return null
    return kcal.number().takeIf { kj.number() / it in 3.9..4.4 }
}

private data class CellValue(val name: String, val value: Double, val index: Int)

private fun horizontalValue(cell: String, index: Int): CellValue? {
    val name = macroTitle.find(cell) ?: return null
    if (cell.take(name.range.first).any { it.isLetterOrDigit() }) return null
    val body = cell.substring(name.range.last + 1)
    if (incompatibleDetail.getValue(name.value).containsMatchIn(body)) return null
    // A total followed by a parenthesized detail is only safe with an explicit subheading.
    val detail = note.matchAt(body, 0)
    val raw = if (detail == null) body else body.substring(detail.range.last + 1).substringBefore('(')
    val value = grams.matchEntire(raw.trim()) ?: return null
    return CellValue(name.value, value.groupValues[1].number(), index)
}

private fun verticalValue(name: String, cell: String, index: Int): CellValue? {
    val key = macroTitle.findAll(name).singleOrNull() ?: return null
    if (secondaryHeading.containsMatchIn(name.take(key.range.first)) ||
        incompatibleDetail.getValue(key.value).containsMatchIn(name) || name.any(Char::isDigit)) return null
    val rows = cell.lines()
    val total = grams.matchEntire(rows.first().trim())?.groupValues?.get(1)?.number() ?: return null
    // When a secondary amount loses its neighbour, it must not become the total.
    // A lone value needs a lone heading, without a damaged qualifier.
    if (rows.size == 1) {
        return if (name == key.value) CellValue(key.value, total, index) else null
    }
    if (rows.size != 2 || key.value == "белки") return null
    val sub = rows.last().trim()
    val part = limit.matchEntire(sub) ?: grams.matchEntire(sub)?.takeIf { subtype.containsMatchIn(name) } ?: return null
    if (part.groupValues[1].number() > total) return null
    return CellValue(key.value, total, index)
}

private fun readValues(horizontal: Boolean, cells: List<String>): List<CellValue>? {
    val text = cells.map { it.lowercase().trim() }
    if (text.any(otherBasis::containsMatchIn)) return null
    val result = mutableListOf<CellValue>()
    if (horizontal) {
        if (text.size != 5 || LabelParser.singleBasis(text.first()) != LabelBasis.PER_100_GRAMS) return null
        for (i in 1..3) result += horizontalValue(text[i], i) ?: return null
        result += CellValue("ккал", energyValue(text.last()) ?: return null, 4)
    } else {
        if (text.size !in 10..20 || text.size % 2 != 0 || "пищевая ценность" !in text[0] ||
            LabelParser.singleBasis(text[1]) != LabelBasis.PER_100_GRAMS) return null
        for (i in 2 until text.size step 2) {
            if ("энергетическая" in text[i]) {
                energyValue(text[i + 1])?.let { result += CellValue("ккал", it, i) }
            } else {
                verticalValue(text[i], text[i + 1], i)?.let(result::add)
            }
        }
    }
    return result.takeIf { it.map(CellValue::name).distinct().size == it.size }
}

// Confirm name, position and value together. Never align lists by the number of surviving cells.
internal fun confirmedLabelCells(horizontal: Boolean, first: List<String>, second: List<String>): ParsedLabel? {
    if (first.size != second.size) return null
    val a = readValues(horizontal, first) ?: return null
    val b = readValues(horizontal, second) ?: return null
    val agreed = a.filter { it in b && it.value > 0 }.associate { it.name to it.value }
    if (agreed.isEmpty() || horizontal && agreed.size != 4) return null
    val protein = agreed["белки"]
    val fat = agreed["жиры"]
    val carbs = agreed["углеводы"]
    val energy = agreed["ккал"]
    if ((protein ?: 0.0) + (fat ?: 0.0) + (carbs ?: 0.0) > 100.0) return null
    if (protein != null && fat != null && carbs != null && energy != null &&
        abs(4 * (protein + carbs) + 9 * fat - energy) > energy * .1) return null
    return ParsedLabel(LabelBasis.PER_100_GRAMS, energy, protein, fat, carbs)
}
