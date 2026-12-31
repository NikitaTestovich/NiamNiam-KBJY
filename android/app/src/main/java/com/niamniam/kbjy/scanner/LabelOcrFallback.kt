package com.niamniam.kbjy.scanner

private val englishBasis = Regex(
    """\b(?:per\s*:?\s*(?:100\s*(?:ml|g|grams?|milliliters|millilitres)\b|(?:1\s+)?(?:serving|slice)\b)|nutrition(?:al)?\s+information\b)""",
    RegexOption.IGNORE_CASE,
)

internal enum class RussianPass { ORIGINAL, SMALLER, EVEN_LIGHTING }

internal fun parseLabelWithRetry(
    text: String,
    readEnglish: () -> String,
    readRussian: (RussianPass) -> String,
): ParsedLabel {
    val primary = LabelParser.parse(text)
    val primaryValues = primary.nutrients()
    if (primary.basis == null || primaryValues.none { it == null }) return primary
    val isEnglish = englishBasis.containsMatchIn(text)
    // With no values there is nothing to compare for agreement or a decimal shift.
    // The only exception is a serving column that can be checked against the original.
    val empty = primaryValues.all { it == null }
    if (empty && (!isEnglish || primary.conflicts.isNotEmpty() || !canConfirmServingHeader(text))) return primary
    val (retry, minimumOverlap) = if (isEnglish) {
        val english = readEnglish()
        val second = LabelParser.parse(english)
        if (empty &&
            second.basis == primary.basis && reviewLabel(second).isEmpty() &&
            LabelParser.confirmedServingRows(text, english) == second) return second
        second to 1
    } else {
        // If only the energy survived a shadow, accept a complete independent reading.
        // Never reconstruct a table from a single matching macronutrient or ambiguous rows.
        if (primary.calories != null && primaryValues.count { it != null } == 1 && primary.conflicts.isEmpty()) {
            val complete = LabelParser.parse(readRussian(RussianPass.EVEN_LIGHTING))
            return if (complete.basis == primary.basis && complete.calories == primary.calories &&
                reviewLabel(complete).isEmpty()) complete else primary
        }
        val mode = if (text.contains("на 100", ignoreCase = true)) RussianPass.SMALLER else RussianPass.ORIGINAL
        LabelParser.parse(readRussian(mode), allowRussianGramLookalike = mode == RussianPass.SMALLER) to 2
    }
    // A lost decimal separator can leave a plausible two-digit amount in a damaged row.
    // Require the same field on a clean second pass, never guess the decimal position.
    if (primary.basis == LabelBasis.PER_100_GRAMS && primary.conflicts.isNotEmpty() &&
        primary.calories == null && primaryValues.count { it != null } == 1) {
        val index = primaryValues.indexOfFirst { it != null }
        val amount = primaryValues[index]!!
        if (amount >= 10 && amount % 1.0 == 0.0 &&
            (retry.basis != primary.basis || retry.conflicts.isNotEmpty() || retry.nutrients()[index] != amount)) {
            val field = listOf(LabelField.PROTEIN, LabelField.FAT, LabelField.CARBS)[index - 1]
            return ParsedLabel(primary.basis, null, null, null, null, primary.conflicts + field)
        }
    }
    if (retry.basis != primary.basis) return primary
    val overlap = primaryValues.zip(retry.nutrients()).filter { (first, second) -> first != null && second != null }
    if (overlap.size < minimumOverlap || overlap.any { (first, second) -> first != second }) {
        return primary.checkDecimalShift(retry)
    }

    return primary.copy(
        calories = primary.calories ?: retry.calories.takeUnless { LabelField.CALORIES in primary.conflicts },
        protein = primary.protein ?: retry.protein.takeUnless { LabelField.PROTEIN in primary.conflicts },
        fat = primary.fat ?: retry.fat.takeUnless { LabelField.FAT in primary.conflicts },
        carbs = primary.carbs ?: retry.carbs.takeUnless { LabelField.CARBS in primary.conflicts },
    )
}

private fun ParsedLabel.nutrients() = listOf(calories, protein, fat, carbs)

private val russianNutrient = Regex("""белк|жир|углевод""", RegexOption.IGNORE_CASE)
internal val printedEnergy = Regex("""(?<![\p{L}\d.,/-])(\d+(?:[.,]\d+)?)\s*ккал(?!\p{L})""", RegexOption.IGNORE_CASE)

private val productHeading = Regex("""(?<![\p{L}\d.,])100\s*г\s*продукта\s+содержат\s*:""")
private val damagedEnergy = Regex("""(?m)^[ \t]*алорийность[ \t]*[-–—][ \t]*\d+(?:[.,]\d+)?[ \t]*ккал(?![\p{L}\d])""")
private val carbAndEnergy = Regex(
    """(?m)^[ \t]*углеводов[ \t]*[-–—][ \t]*(\d{1,3}(?:[.,]\d+)?)[ \t]*г[.,]?[ \t]*\r?\n""" +
        """[ \t]*калорийность[ \t]*[-–—][ \t]*\d+(?:[.,]\d+)?[ \t]*ккал[.]?[ \t]*$"""
)

// An incomplete title only requests a retry. Require two complete adjacent rows
// and the same printed energy as the original before importing either number.
internal fun ParsedLabel.recoverProductRows(primary: String, read: (enlarge: Boolean) -> String): ParsedLabel {
    if (basis != LabelBasis.PER_100_GRAMS || conflicts.isNotEmpty() || calories != null ||
        carbs != null || protein == null || fat == null) return this
    val raw = primary.lowercase()
    if (!damagedEnergy.containsMatchIn(raw) || "углевод" in raw) return this
    fun energy(text: String): Double? {
        if (LabelParser.singleBasis(text) != basis) return null
        val heading = productHeading.findAll(text).singleOrNull() ?: return null
        val value = printedEnergy.findAll(text).singleOrNull() ?: return null
        if (value.range.first <= heading.range.last) return null
        return value.groupValues[1].replace(',', '.').toDouble()
    }
    val kcal = energy(raw) ?: return this
    if (kcal <= 0) return this
    fun confirmed(enlarge: Boolean): Double? {
        val text = read(enlarge).lowercase()
        if (energy(text) != kcal || text.split("углевод").size != 2) return null
        val rows = carbAndEnergy.find(text) ?: return null
        val other = LabelParser.parse(text)
        if (other.conflicts.isNotEmpty() || (other.protein != null && other.protein != protein) ||
            (other.fat != null && other.fat != fat)) return null
        return rows.groupValues[1].replace(',', '.').toDouble().takeIf { it <= 100.0 }
    }
    val grams = confirmed(false) ?: return this
    if (confirmed(true) != grams) return this
    return copy(calories = kcal, carbs = grams)
}

// A missing header must never be inferred from portion weight or the nutritional values.
internal fun recoverMissingHeader(text: String, read: (Int) -> String): ParsedLabel? {
    if (LabelParser.hasBasisHeader(text) || !russianNutrient.containsMatchIn(text)) return null
    val token = printedEnergy.findAll(text).singleOrNull() ?: return null
    val energy = token.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
    val first = LabelParser.parse(read(800))
    if (first.basis != LabelBasis.PER_100_GRAMS || first.calories != energy ||
        reviewLabel(first).isNotEmpty()) return null
    return first.takeIf { it == LabelParser.parse(read(1100)) }
}
