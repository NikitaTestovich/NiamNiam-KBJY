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
    val (retry, minimumOverlap) = if (englishBasis.containsMatchIn(text)) {
        LabelParser.parse(readEnglish()) to 1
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
