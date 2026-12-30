package com.niamniam.kbjy.scanner

// A mixed-language pass can read "per" as Cyrillic "рег" or "мл" as "mn".
// These hints only select a retry. Never infer a basis or a digit from a hint.
private const val divider = """(?:\s+|\s*[|_—–-]+[a-z]?\s*)"""
private val damagedEnglish = Regex("""(?:nutrition\s+)?рег\s+100\s*g(${divider}per\s+serving)?""")
private val damagedRussian = Regex("""(?:ha|на)\s+100\s*mn""")
private val englishHeading = Regex("""(?:nutrition\s+)?per\s+100\s*g(${divider}per\s+serving)?""")
private val russianHeading = Regex("""на\s+100\s*мл""")
private const val amount = """(\d{1,4}(?:[.,]\d{1,3})?)"""
private val row = Regex("""(energy|protein|fat|carbohydrates?|энергия|белки|жиры|углеводы)\s*$amount\s*(kcal|ккал|g|г)(?:\s+(\S+(?:\s+(?:g|kcal))?))?""")
private val unreadableUnit = Regex("""[a-z0-9]{1,5}""")
private val secondAmount = Regex("""$amount\s*(g|kcal)""")

private data class SmallRow(val first: String, val second: Double?)

private fun smallRows(lines: List<String>, twoColumns: Boolean): List<SmallRow>? {
    if (lines.size != 4) return null
    return lines.map { line ->
        val (title, first, unit, tail) = row.matchEntire(line)?.destructured ?: return null
        if (twoColumns != tail.isNotEmpty()) return null
        val energy = title == "energy" || title == "энергия"
        if (energy != (unit == "kcal" || unit == "ккал")) return null
        val second = secondAmount.matchEntire(tail)
        if (second != null && second.groupValues[2] != unit) return null
        if (tail.isNotEmpty() && second == null && !unreadableUnit.matches(tail)) return null
        SmallRow("$title $first $unit".replace(',', '.'), second?.groupValues?.get(1)?.replace(',', '.')?.toDouble())
    }
}

private fun String.panelLines() = lowercase().lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()

internal fun recoverSmallPrint(primary: String, read: (language: String, enlarged: Boolean) -> String): ParsedLabel? {
    val lines = primary.panelLines()
    val heading = lines.firstOrNull() ?: return null
    val english = damagedEnglish.matchEntire(heading)
    if (english == null && !damagedRussian.matches(heading)) return null
    val twoColumns = english?.groups?.get(1) != null
    val rows = smallRows(lines.drop(1), twoColumns) ?: return null
    val language = if (english != null) "eng" else "rus"
    val basis = if (english != null) LabelBasis.PER_100_GRAMS else LabelBasis.PER_100_MILLILITERS
    val original = LabelParser.parseConfirmedRows(rows.joinToString("\n") { it.first }, basis)
    if (reviewLabel(original).isNotEmpty()) return null

    var complete = false
    val portions = rows.map { it.second }.toMutableList()
    for (enlarged in listOf(false, true)) {
        val text = read(language, enlarged)
        val retry = text.panelLines()
        val header = retry.firstOrNull() ?: return null
        if (english != null) {
            val confirmed = englishHeading.matchEntire(header) ?: return null
            if ((confirmed.groups[1] != null) != twoColumns) return null
        } else if (!russianHeading.matches(header)) return null
        val values = smallRows(retry.drop(1), twoColumns) ?: return null
        for ((i, value) in values.withIndex()) {
            if (value.first != rows[i].first) return null
            if (value.second != null) {
                if (portions[i] != null && portions[i] != value.second) return null
                portions[i] = value.second
            }
        }
        if (!twoColumns || values.all { it.second != null }) {
            if (LabelParser.parse(text) != original) return null
            complete = true
        }
    }
    return original.takeIf { complete }
}
