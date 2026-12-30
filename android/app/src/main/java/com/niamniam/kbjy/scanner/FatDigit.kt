package com.niamniam.kbjy.scanner

private val heading = Regex("""на\s+100\s*г""")
internal val ambiguousFat = Regex("""жиры\s+з\s*г""")
private val otherAmount = Regex("""(?:белки|углеводы)\s+\d{1,3}(?:[.,]\d{1,3})?\s*г""")
private val caloriesRow = Regex("""энергия\s+\d{1,4}(?:[.,]\d{1,3})?\s*ккал""")

private fun ParsedLabel.onlyFatMissing() = basis == LabelBasis.PER_100_GRAMS &&
    conflicts.isEmpty() && fat == null &&
    reviewLabel(this) == setOf(LabelIssue(LabelField.FAT, IssueReason.MISSING))

// Never parse a letter as an amount. It can only request a crop of the original glyph.
internal fun needsFatDigit(text: String): Boolean {
    if (!text.contains('з', ignoreCase = true)) return false
    val lines = text.lowercase().lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    return lines.size == 5 && heading.matches(lines.first()) &&
        lines.count(ambiguousFat::matches) == 1 && lines.count(otherAmount::matches) == 2 &&
        lines.count(caloriesRow::matches) == 1 && LabelParser.parse(text).onlyFatMissing()
}

internal fun ParsedLabel.confirmFatDigit(first: String, second: String): ParsedLabel {
    if (first != "3" || second != first || !onlyFatMissing()) return this
    return copy(fat = first.toDouble())
}
