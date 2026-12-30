package com.niamniam.kbjy.scanner

import kotlin.math.abs

private val drinkTitles = mapOf(
    LabelField.FAT to Regex("""(?:t[łlt]uszcz|ttuszz)"""),
    LabelField.CARBS to Regex("""w[eę]glowodany"""),
    LabelField.PROTEIN to Regex("""bia[łlt]ko"""),
)
private val decimalGrams = Regex("""(\d{1,2})[.,](\d) *g""")
private val wholeGrams = Regex("""(\d{1,3}) *g""")
private val percentage = Regex("""\d{1,3}%""")

private fun String.title() = trimStart('_', '‘', '\'', ' ').lowercase()

// A damaged unit or separator can nominate a cell, but never supplies its value.
private fun String.compatibleWith(grams: String): Boolean {
    val digits = grams.removeSuffix("g").trim().replace('.', ',')
    val text = lowercase().replace('.', ',')
    return listOf(digits, digits.replace(",", "")).any { text == it + "g" || text == it + "9" || text == it + "q" }
}

private fun String.drinkRow(title: Regex): List<String>? {
    val row = lineSequence().map { it.trim().title().split(Regex("""\s+""")) }
        .singleOrNull { title.matches(it.first()) } ?: return null
    return row.filterNot { it == "—" }.takeIf { it.size == 4 && percentage.matches(it.last()) }
}

internal fun ParsedLabel.confirmDrinkDecimals(
    volume: Int, words: List<TableLine>, retry: String, read: (TableLine, Int) -> String,
): ParsedLabel {
    if (basis != LabelBasis.PER_100_MILLILITERS || calories == null || conflicts.isNotEmpty() ||
        volume <= 0 || fat != null || carbs != null || protein != null) return this
    fun amount(field: LabelField): Double? {
        val title = drinkTitles.getValue(field)
        val heading = words.singleOrNull { title.matches(it.text.title()) } ?: return null
        val row = words.filter { (it.top + it.bottom) / 2 in heading.top until heading.bottom }
            .filterNot { it.text == "_" || it.text == "—" }
        if (row.size != 4 || row.first() != heading || !percentage.matches(row.last().text) ||
            row.zipWithNext().any { (a, b) -> a.right >= b.left }) return null
        val repeated = retry.drinkRow(title) ?: return null
        if (repeated.last() != row.last().text) return null
        fun confirmed(index: Int): String? {
            val cell = row[index]
            val first = read(cell, 84)
            if (!decimalGrams.matches(first) && !(index == 2 && wholeGrams.matches(first))) return null
            if (!cell.text.compatibleWith(first) || !repeated[index].compatibleWith(first)) return null
            return first.takeIf { read(cell, 112) == it }
        }
        fun String.value() = removeSuffix("g").trim().replace(',', '.').toDouble()
        val per100 = confirmed(1)?.value() ?: return null
        val serving = confirmed(2) ?: return null
        // Serving sizes can be rounded to whole grams even when the first column
        // prints tenths. Use both rounding intervals only to reject a mismatch.
        val factor = volume / 100.0
        val tolerance = 0.05 * factor + if (wholeGrams.matches(serving)) 0.5 else 0.05
        return per100.takeIf { it > 0 && serving.value() > 0 && abs(it * factor - serving.value()) <= tolerance + 1e-8 }
    }
    return copy(fat = amount(LabelField.FAT), carbs = amount(LabelField.CARBS), protein = amount(LabelField.PROTEIN))
}
