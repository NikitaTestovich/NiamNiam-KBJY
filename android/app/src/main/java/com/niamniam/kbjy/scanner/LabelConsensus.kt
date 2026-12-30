package com.niamniam.kbjy.scanner

// Keep the raw parser useful for diagnostics. Never prefill a known invalid amount in the editor.
internal fun ParsedLabel.safeForAutofill(): ParsedLabel {
    val invalid = reviewLabel(this).filter { it.reason == IssueReason.RANGE }.mapTo(mutableSetOf()) { it.field }
    // Use the catalog ceiling only for OCR per 100 g. A missing decimal
    // separator can survive both passes, including a retry on a single row.
    if (basis == LabelBasis.PER_100_GRAMS &&
        ((calories != null && calories > 1000) || alternatives[LabelField.CALORIES].orEmpty().any { it > 1000 })) {
        invalid += LabelField.CALORIES
    }
    return if (invalid.isEmpty()) this else without(invalid).copy(alternatives = alternatives - invalid)
}

private fun ParsedLabel.without(fields: Set<LabelField>) = copy(
    calories = calories.takeUnless { LabelField.CALORIES in fields },
    protein = protein.takeUnless { LabelField.PROTEIN in fields },
    fat = fat.takeUnless { LabelField.FAT in fields },
    carbs = carbs.takeUnless { LabelField.CARBS in fields },
    conflicts = conflicts + fields,
)

internal fun ParsedLabel.checkDecimalShift(other: ParsedLabel): ParsedLabel {
    if (basis == null || basis != other.basis) return this
    val suspect = mutableSetOf<LabelField>()
    val readings = mutableMapOf<LabelField, List<Double>>()
    fun compare(field: LabelField, a: Double?, b: Double?) {
        if (a == null || b == null || a == b) return
        if (a == 0.0 || b == 0.0 || a * 10 == b || b * 10 == a) {
            suspect += field
            // Only offer the two observed values when both fit the same printed basis.
            if (LabelField.BASIS !in conflicts && LabelField.BASIS !in other.conflicts &&
                reviewLabel(this).none { it.field == field } && reviewLabel(other).none { it.field == field }) {
                readings[field] = listOf(a, b)
            }
        }
    }
    compare(LabelField.CALORIES, calories, other.calories)
    compare(LabelField.PROTEIN, protein, other.protein)
    compare(LabelField.FAT, fat, other.fat)
    compare(LabelField.CARBS, carbs, other.carbs)
    return without(suspect).copy(alternatives = readings)
}

internal fun ParsedLabel.fillConfirmed(first: String, second: String): ParsedLabel {
    if (basis != LabelBasis.PER_100_GRAMS ||
        LabelParser.singleBasis(first) != basis || LabelParser.singleBasis(second) != basis) return this
    val a = LabelParser.parse(first)
    val b = LabelParser.parse(second)
    if (a.calories == null || a.calories <= 0 || a.calories != b.calories ||
        (calories != null && calories != a.calories)) return this
    fun confirmed(field: LabelField, old: Double?, left: Double?, right: Double?): Double? {
        if (old != null || field in conflicts) return old
        return left?.takeIf { it == right && it > 0 && it <= 100 }
    }
    return copy(
        calories = a.calories.takeUnless { LabelField.CALORIES in conflicts },
        protein = confirmed(LabelField.PROTEIN, protein, a.protein, b.protein),
        fat = confirmed(LabelField.FAT, fat, a.fat, b.fat),
        carbs = confirmed(LabelField.CARBS, carbs, a.carbs, b.carbs),
    )
}

internal fun confirmedGrid(first: String, second: String): ParsedLabel? {
    if (LabelParser.singleBasis(first) != LabelBasis.PER_100_GRAMS ||
        LabelParser.singleBasis(second) != LabelBasis.PER_100_GRAMS) return null
    val table = LabelParser.parse(first)
    return table.takeIf { reviewLabel(it).isEmpty() && it == LabelParser.parse(second) }
}

private val carbRow = Regex("""(?m)^[ \t]*углевод(?:ы|ов)?[ \t:—-]*(?:\r?\n[ \t]*){0,2}(\d+(?:[.,]\d+)?)[ \t]*г[ \t]*$""", RegexOption.IGNORE_CASE)
private val carbTitle = Regex("углевод", RegexOption.IGNORE_CASE)

private fun Regex.singleNumber(text: String) =
    findAll(text).singleOrNull()?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()

// Sparse layout may separate a name and a number. The contrast pass must see them on one line.
internal fun ParsedLabel.confirmDrink(sparse: String, contrast: String): ParsedLabel {
    if (basis != LabelBasis.PER_100_MILLILITERS || calories == null || carbs != null || conflicts.isNotEmpty() ||
        LabelParser.singleBasis(sparse) != basis ||
        (LabelParser.hasBasisHeader(contrast) && LabelParser.singleBasis(contrast) != basis)) return this
    for (text in listOf(sparse, contrast)) {
        if (printedEnergy.singleNumber(text) != calories || carbTitle.findAll(text).count() != 1) return this
    }
    val amount = carbRow.singleNumber(sparse) ?: return this
    if (amount <= 0 || amount > 100 || contrast.lines().none { carbRow.singleNumber(it) == amount }) return this
    return copy(carbs = amount)
}
