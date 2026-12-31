package com.niamniam.kbjy.scanner

import kotlin.math.abs

private val heading = Regex("""(?<!\p{L})пищев[а-яё]{2}\s+цен[а-яё]{2,6}[» ,.:;\s]*100\s*(г|мл)(?![\p{L}\d/])""")
private val multipleUnits = Regex("""(?<![\d.,])100\s*(мл|г|ml|g)(?!\p{L})""")
private val competingBasis = Regex("""порци|ломтик|суточн|serving|slice|portion|daily value""")
private fun energyPairPattern(kj: String) =
    Regex("""(?<![\p{L}\d.,])($kj)\s*кдж\s*[/(]\s*(\d{1,3}(?:[.,]\d+)?)\s*ккал(?![\p{L}\d])""")
internal val printedEnergyPair = energyPairPattern("""\d{1,4}""")
private val lineEnergyPair = energyPairPattern("""\d{1,4}(?:[.,]\d{1,2})?""")
private val title = Regex("""(?:энергетическая\s+ценность|калорийность)\)?\s*[:—–-]?\s*(?:100\s*(?:г|мл)\s+\p{L}+\s*:\s*)?$""")
private val kcal = Regex("ккал")

private val splitKjHeading = Regex("""энергетическая[ \t]+ценность[ \t]*[-—–:]?[ \t]*\r?\n[ \t°_]*$""")
private val splitKjRow = Regex(
    """(?m)^[ \t°_]*(\d{1,3})[ \t]*ккал[ \t]*\/[ \t]*(\d{2})[ .](\d{2})[ \t]*кдж[ \t.]*$"""
)

// Keep the printed kcal only when a second reading preserves both quantities.
internal fun ParsedLabel.confirmCaloriesBesideSplitKj(primary: String, read: () -> String): ParsedLabel {
    if (basis != LabelBasis.PER_100_GRAMS || calories != null || conflicts.isNotEmpty()) return this
    val protein = protein ?: return this
    val fat = fat ?: return this
    val carbs = carbs ?: return this
    fun pair(text: String): Pair<Int, Int>? {
        if (competingBasis.containsMatchIn(text) || kcal.findAll(text).count() != 1) return null
        val row = splitKjRow.findAll(text).singleOrNull() ?: return null
        val (calories, hundreds, remainder) = row.destructured
        return calories.toInt() to (hundreds + remainder).toInt()
    }
    val original = primary.lowercase()
    val row = splitKjRow.find(original) ?: return this
    if (!splitKjHeading.containsMatchIn(original.take(row.range.first))) return this
    val (energy, kj) = pair(original) ?: return this
    val estimate = 4 * (protein + carbs) + 9 * fat
    if (kj.toDouble() / energy !in 3.9..4.4 || abs(estimate - energy) > 0.1 * energy) return this
    val repeated = read().lowercase()
    if (LabelParser.hasBasisHeader(repeated) && LabelParser.singleBasis(repeated) != basis) return this
    if (pair(repeated) != (energy to kj)) return this
    return copy(calories = energy.toDouble())
}

internal data class LineReading(val basis: LabelBasis, val kj: Double, val calories: Double)

internal fun lineCandidate(text: String, requireTitle: Boolean = true): LineReading? {
    val lower = text.lowercase()
    if (competingBasis.containsMatchIn(lower)) return null
    val header = heading.findAll(lower).singleOrNull() ?: return null
    val unit = header.groupValues[1]
    if (multipleUnits.findAll(lower).any { it.groupValues[1] != unit }) return null
    if (kcal.findAll(lower).count() != 1) return null
    val pair = lineEnergyPair.find(lower, header.range.last + 1) ?: return null
    if (requireTitle && !title.containsMatchIn(lower.substring(header.range.last + 1, pair.range.first))) return null
    val kj = pair.groupValues[1].replace(',', '.').toDouble()
    val calories = pair.groupValues[2].replace(',', '.').toDouble()
    if (kj / calories !in 3.9..4.4) return null
    val basis = if (unit == "г") LabelBasis.PER_100_GRAMS else LabelBasis.PER_100_MILLILITERS
    return LineReading(basis, kj, calories)
}

private const val number = """[ \t]*[—–:-][ \t]*(\d{1,3}(?:[.,]\d{1,2})?)"""
private val grouped = Regex(
    """(?m)^[ \t]*белк[аи]$number;[ \t]*жир[аы]$number;[ \t]*углеводы$number[ \t]*г\.?[ \t]*$"""
)
private val nutrient = Regex("""(?<!\p{L})(?:белк|жир|углевод)""")

internal fun recoverPrintedLines(primary: String, repeated: String, readDrinkRow: () -> String = { "" }): ParsedLabel? {
    val first = lineCandidate(primary) ?: return null
    if (first != lineCandidate(repeated, requireTitle = false)) return null
    val result = ParsedLabel(first.basis, first.calories, null, null, null)
    val raw = primary.lowercase()
    // Both anchors were verified by lineCandidate. Do not import a list outside that panel.
    val panel = lineEnergyPair.split(heading.split(raw, limit = 2).last(), limit = 2).first()
    if (first.basis == LabelBasis.PER_100_MILLILITERS) {
        return confirmDrinkRow(raw, panel, result, readDrinkRow)
    }
    if (nutrient.findAll(raw).count() != 3) return result
    val row = grouped.find(panel) ?: return result
    val (protein, fat, carbs) = row.groupValues.drop(1).map { it.replace(',', '.').toDouble() }
    // A single trailing gram unit applies only to a complete list. Reject implausible
    // decimal shifts without recalculating any of the printed amounts.
    if (protein + fat + carbs > 100 || abs(4 * (protein + carbs) + 9 * fat - first.calories) > first.calories * .08) return result
    return result.copy(protein = protein, fat = fat, carbs = carbs)
}
