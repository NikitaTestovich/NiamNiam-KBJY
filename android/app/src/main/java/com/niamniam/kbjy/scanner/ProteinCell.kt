package com.niamniam.kbjy.scanner

// A damaged heading can schedule another read, but cannot confirm the nutrient.
private val possibleProtein = Regex("""б[а-яё]{2}ки""")
private val gramsOnly = Regex("""(\d{1,3}(?:[.,]\d{1,2})?)[ \t]*г""")
private val damagedDecimal = Regex("""(\d{1,2})[а-яё]?[.,]([а-яё\d]{1,2})[ \t]*г""")

private fun compatibleAmount(original: String, confirmed: String): Boolean {
    val text = original.lowercase().trim()
    val clean = gramsOnly.matchEntire(text)
    if (clean != null) return clean.groupValues[1].replace(',', '.').toDouble() == confirmed.toDouble()
    val (whole, fraction) = damagedDecimal.matchEntire(text)?.destructured ?: return false
    val digits = confirmed.substringAfter('.', "")
    return whole == confirmed.substringBefore('.') && digits.length == fraction.length &&
        fraction.indices.all { fraction[it].isLetter() || fraction[it] == digits[it] }
}

internal fun RuledLabel.confirmWithProteinRetry(
    first: List<String>, second: List<String>, read: (LabelCell, Int) -> String,
): ParsedLabel? {
    val partial = confirmedLabelCells(horizontal, first, second) ?: return null
    if (horizontal || partial.protein != null || cells.size != first.size) return partial
    val passes = listOf(first, second)
    val i = (2 until cells.size step 2).singleOrNull { row ->
        passes.any { possibleProtein.matches(it[row].lowercase().trim()) }
    } ?: return partial
    if (i < 4 || i + 2 >= cells.size || !passes.all { possibleProtein.matches(it[i].lowercase().trim()) }) return partial

    val box = cells[i]
    val margin = (box.bottom - box.top) * 15 / 100
    val title = box.copy(top = box.top - margin, bottom = box.bottom + margin)
    if (title.top < cells[i - 2].bottom || title.bottom > cells[i + 2].top) return partial
    for (height in listOf(45, 96)) {
        if (!read(title, height).trim().equals("белки", ignoreCase = true)) return partial
    }
    // Keep the number crop fixed. Never repair digits or infer a missing decimal point.
    val amounts = listOf(45, 64).map { height ->
        val raw = read(cells[i + 1], height).lowercase().trim()
        gramsOnly.matchEntire(raw)?.groupValues?.get(1)?.replace(',', '.') ?: return partial
    }
    val value = amounts.first()
    if (value != amounts.last() || !passes.all { compatibleAmount(it[i + 1], value) }) return partial
    fun List<String>.confirmed() = toMutableList().apply {
        set(i, "Белки")
        set(i + 1, "$value г")
    }
    return confirmedLabelCells(false, first.confirmed(), second.confirmed()) ?: partial
}
