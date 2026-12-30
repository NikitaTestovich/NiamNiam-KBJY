package com.niamniam.kbjy.scanner

import kotlin.math.abs

private const val number = """(\d{1,4}(?:[.,]\d{1,3})?)"""
private const val separator = """(?:[ \t]*\|[ \t]*|[ \t]+)"""
private val portion = Regex("""[ \t]*:?[ \t]*\(?[ \t]*$number[ \t]*(мл|ml|г|g)[ \t]*\)?""")
private val servingHint = Regex("""(?<!\p{L})serving[ \t]*\(?[ \t]*$number(?![\d.,])[ \t]*(\p{L}*)""")
private val hundred = Regex("""(?<!\p{L})per[ \t]+100[ \t]*(g|ml)(?!\p{L})""")

internal fun canConfirmServingHeader(text: String): Boolean {
    val lower = text.lowercase()
    return hundred.containsMatchIn(lower) && servingHint.containsMatchIn(lower)
}

// Mixed-language OCR may lose "Per" or the portion unit. The English pass must
// supply both; the original must still show the same amount and column order.
internal fun matchingServingHeader(text: String, index: Int, factor: Double): Boolean {
    val header = hundred.findAll(text).singleOrNull() ?: return false
    val portion = servingHint.findAll(text).singleOrNull() ?: return false
    val unit = portion.groupValues[2]
    // Cyrillic д is a common OCR substitution for the printed g.
    if (unit.isNotEmpty() && unit != header.groupValues[1] &&
        !(unit in setOf("д", "г") && header.groupValues[1] == "g")) return false
    val span = text.substring(minOf(header.range.first, portion.range.first), maxOf(header.range.last, portion.range.last) + 1)
    return '\n' !in span && (header.range.first < portion.range.first) == (index == 0) &&
        portion.groupValues[1].amount() / 100 == factor
}

private val shared = Regex(
    """(?m)^[ \t]*(белки|жиры|углеводы|protein|(?:total )?fat|(?:total )?carbohydrates?|carbs|энергия|энергетическая ценность|energy|calories)""" +
        """[ \t]*(?:,[ \t]*(г|g|ккал|kcal)|\((г|g|ккал|kcal)\))$separator$number$separator$number[ \t]*$"""
)
private const val energyStart = """(?m)^[ \t]*(?:энергия|энергетическая ценность|energy)"""
private const val slash = """[ \t]*/[ \t]*"""
private const val energyUnits = """(?:(?:кдж|kj)$slash(?:ккал|kcal)|(?:ккал|kcal)$slash(?:кдж|kj))"""
private val slashPairs = Regex(
    """$energyStart(?:,[ \t]*$energyUnits|[ \t]*\($energyUnits\))""" +
        """$separator$number$slash$number$separator$number$slash$number[ \t]*$"""
)
private val energyPairs = Regex(
    """$energyStart,[ \t]*(?:(?:кдж|kj)[ \t]*\((?:ккал|kcal)\)|(?:ккал|kcal)[ \t]*\((?:кдж|kj)\))""" +
        """$separator$number[ \t]*\($number\)$separator$number[ \t]*\($number\)[ \t]*$"""
)

private fun String.amount() = replace(',', '.').toDouble()

internal fun servingFactor(afterHeader: String, basis: LabelBasis): Double? {
    val (value, unit) = portion.matchEntire(afterHeader)?.destructured ?: return null
    val volume = unit == "мл" || unit == "ml"
    if (volume != (basis == LabelBasis.PER_100_MILLILITERS)) return null
    return value.amount().takeIf { it > 0 }?.div(100)
}

// Keep both printed values for the usual conflict and column checks.
internal fun expandServingUnits(text: String): String = shared.replace(text) { match ->
    val (title, plain, bracket, first, second) = match.destructured
    val unit = plain.ifEmpty { bracket }
    "$title $first $unit $second $unit"
}.let { rows ->
    energyPairs.replace(slashPairs.replace(rows, ::explicitEnergy), ::explicitEnergy)
}

private fun explicitEnergy(match: MatchResult): String {
    val (first, second, third, fourth) = match.destructured
    val header = match.value
    return if (header.indexOfAny(listOf("кдж", "kj")) < header.indexOfAny(listOf("ккал", "kcal"))) {
        "energy $first kj $second kcal $third kj $fourth kcal"
    } else {
        "energy $second kj $first kcal $fourth kj $third kcal"
    }
}

private val kjUnit = Regex("""(?<!\p{L})(?:kj|кдж)(?!\p{L})""")
private val kjAmount = Regex("""(?<![\p{L}\d.,-])$number[ \t]*(?:kj|кдж)(?!\p{L})""")

internal fun energyColumnsAgree(row: String, calories: List<Double?>): Boolean {
    if (!kjUnit.containsMatchIn(row)) return true
    val amounts = kjAmount.findAll(row).map { it.groupValues[1].amount() }.toList()
    if (amounts.size != 2 || kjUnit.findAll(row).count() != 2) return false
    return amounts.indices.all { i ->
        val kcal = calories[i] ?: return false
        if (kcal == 0.0) amounts[i] == 0.0 else amounts[i] / kcal in 3.9..4.4
    }
}

// Use the ratio only to reject a suspect row. Never calculate an absent value.
internal fun servingAgrees(values: List<Double?>, index: Int, factor: Double?, field: LabelField): Boolean {
    if (factor == null) return true
    val per100 = values[index] ?: return false
    val perServing = values[1 - index] ?: return false
    val precision = if (field == LabelField.CALORIES) 0.5 else 0.05
    return abs(per100 * factor - perServing) <= precision * (1 + factor) + 1e-8
}
