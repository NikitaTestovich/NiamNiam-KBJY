package com.niamniam.kbjy.scanner

private val aminoTitle = Regex("""аминокислотный\s+состав""", RegexOption.IGNORE_CASE)
private val productTitle = Regex("""(?<![\d.,])100\s*г\s*продукта(?!\p{L})""", RegexOption.IGNORE_CASE)
private val calorieTitle = Regex("""ценность\s*\(?калорийность""", RegexOption.IGNORE_CASE)
private val calorieAmount = Regex("""(?<![\p{L}\d.,<>])(\d{1,3})\s*ккал(?!\p{L})""", RegexOption.IGNORE_CASE)
private val competing = Regex(
    """порци|serving|ломтик|(?<!\p{L})per\s|на\s+\d|100\s*(?:мл|ml)|суточн|насыщенн|сахар""",
    RegexOption.IGNORE_CASE,
)
private val decimalGrams = Regex("""(\d{1,2}[.,]\d{1,2})\s*г""", RegexOption.IGNORE_CASE)
private val fatTitle = Regex("""жиры\s*[-–—]?""", RegexOption.IGNORE_CASE)
private val proteinTitle = Regex("""белки\s*[-–—]?""", RegexOption.IGNORE_CASE)
private val carbTitle = Regex("""углеводы\s*[-–—]?""", RegexOption.IGNORE_CASE)

internal fun hasAminoTable(text: String) = aminoTitle.containsMatchIn(text)

private fun TableLine.overlaps(other: TableLine) = left < other.right && other.left < right
private fun TableLine.sameRow(other: TableLine) =
    2 * (minOf(bottom, other.bottom) - maxOf(top, other.top)) >= minOf(height, other.height)
private val TableLine.height get() = bottom - top

private fun List<TableLine>.uniqueLine(pattern: Regex): TableLine? {
    val line = singleOrNull { pattern.containsMatchIn(it.text) } ?: return null
    return line.takeIf { pattern.findAll(it.text).singleOrNull() != null }
}

// An amino acid panel has its own "per 100 g" heading. Keep it outside the
// proposed crop even when the words "protein" or "100 g" appear in both panels.
internal fun nutritionBesideAmino(width: Int, height: Int, lines: List<TableLine>): PixelCrop? {
    val other = lines.uniqueLine(aminoTitle) ?: return null
    val title = lines.uniqueLine(productTitle) ?: return null
    val caption = lines.uniqueLine(calorieTitle) ?: return null
    val kcal = lines.uniqueLine(calorieAmount) ?: return null
    if (title.bottom > other.top || other.bottom > caption.top || caption.bottom > kcal.top ||
        !title.overlaps(caption) || !caption.overlaps(kcal) || kcal.top - caption.bottom > kcal.height) return null
    val left = if (title.left >= other.right) other.right + other.height else 0
    val right = if (title.right <= other.left) other.left - other.height else width
    if (title.overlaps(other) || listOf(title, caption, kcal).any { it.left < left || it.right > right }) return null
    val top = maxOf(0, title.top - title.height)
    val bottom = minOf(height, kcal.bottom + kcal.height)
    return PixelCrop(left, top, right, bottom)
}

internal fun panelCalories(text: String): Int? {
    if (!calorieTitle.containsMatchIn(text)) return null
    val amount = calorieAmount.findAll(text).singleOrNull() ?: return null
    return amount.groupValues[1].toInt().takeIf { it > 0 }
}

internal data class PanelReading(
    val kj: Int, val kcal: Int, val fat: Double?, val carbs: Double, val protein: Double? = null,
)

private fun grams(text: String) = decimalGrams.matchEntire(text.trim())?.groupValues?.get(1)
    ?.replace(',', '.')?.toDouble()

// Locate each value directly underneath its own heading. Never use column
// order to infer the identity of an unreadable nutrient.
internal fun readNutritionPanel(lines: List<TableLine>, retry: (LabelCell) -> String): PanelReading? {
    if (lines.any { hasAminoTable(it.text) || competing.containsMatchIn(it.text) }) return null
    fun single(pattern: Regex) = lines.singleOrNull { pattern.matches(it.text.trim()) }
    val title = lines.uniqueLine(productTitle) ?: return null
    val caption = lines.uniqueLine(calorieTitle) ?: return null
    val energy = lines.uniqueLine(calorieAmount) ?: return null
    val pair = printedEnergyPair.matchEntire(energy.text.trim().lowercase()) ?: return null
    val kj = pair.groupValues[1].toInt()
    val kcal = pair.groupValues[2].toIntOrNull() ?: return null
    if (kj.toDouble() / kcal !in 3.9..4.4 || !title.overlaps(caption) ||
        !caption.overlaps(energy) || caption.bottom > energy.top) return null
    val fat = single(fatTitle) ?: return null
    val carbs = single(carbTitle) ?: return null
    if (fat.overlaps(carbs) || fat.bottom <= carbs.top || carbs.bottom <= fat.top ||
        minOf(fat.top, carbs.top) < title.bottom) return null
    fun below(name: TableLine) = lines.singleOrNull {
        it.top >= name.bottom && it.bottom <= caption.top && name.overlaps(it)
    }
    val carbValue = below(carbs) ?: return null
    val carbohydrate = grams(carbValue.text) ?: return null
    val cell = below(fat)
    val fatValue = if (cell == null || cell.overlaps(carbValue) ||
        cell.top >= carbValue.bottom || cell.bottom <= carbValue.top) null
    else if (cell.text.any(Char::isDigit)) grams(cell.text)
    else {
        val pad = cell.height / 4
        val box = LabelCell(cell.left - 2 * pad, cell.top - pad, cell.right + 2 * pad, cell.bottom + pad)
        if (box.left < 0 || box.bottom > caption.top || box.left < carbValue.right && box.right > carbValue.left) null
        else grams(retry(box))
    }
    // A crease can erase the first heading. Do not treat a percentage above
    // the table, or an unlabelled first column, as a protein measurement.
    val protein = single(proteinTitle)?.takeIf {
        it.top >= title.bottom && it.sameRow(fat) && it.sameRow(carbs) &&
            !it.overlaps(fat) && !it.overlaps(carbs)
    }?.let { below(it) }?.takeIf {
        it.sameRow(carbValue) && !it.overlaps(carbValue) && !it.overlaps(fat) &&
            !it.overlaps(carbs) && (cell == null || !it.overlaps(cell))
    }?.let { grams(it.text) }
    return PanelReading(kj, kcal, fatValue, carbohydrate, protein)
}

internal fun confirmNutritionPanel(calories: Int, read: (Int) -> PanelReading?): ParsedLabel? {
    val first = read(165) ?: return null
    if (first.kcal != calories) return null
    val second = read(180) ?: return null
    if (first.kj != second.kj || first.kcal != second.kcal || first.carbs != second.carbs) return null
    val fat = first.fat?.takeIf { it == second.fat }
    if ((fat ?: 0.0) + first.carbs > 100.0) return null
    val protein = first.protein?.takeIf {
        it == second.protein && it + (fat ?: 0.0) + first.carbs <= 100.0
    }
    return ParsedLabel(LabelBasis.PER_100_GRAMS, calories.toDouble(), protein, fat, first.carbs)
}
