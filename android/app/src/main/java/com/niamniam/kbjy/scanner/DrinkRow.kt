package com.niamniam.kbjy.scanner

// A damaged gram symbol can look like punctuation. Require the two named decimal
// amounts in the same order in both the panel and an isolated reading of the row.
private const val amount = """[ \t]*[—–:-][ \t]*(\d{1,2}[.,]\d{1,2})"""
// Angle marks can separate fields only before another title, never before an amount.
private const val gap = """[ \t]*(?:[гg©;,]|[‹<](?=[ \t]*\p{L}))?[ \t]*"""
private val pair = Regex(
    """белки$amount${gap}жиры$amount$gap""" +
        """(\p{L}+[ \t]*[—–:-][ \t]*\d+(?:[.,]\d+)?[ \t]*[гg]?[.;]?)?"""
)
private val carbohydrate = Regex("""углеводы$amount[ \t]*[гg]?[.;]?""")
private val proteinTitle = Regex("""(?<!\p{L})белк""")
private val fatTitle = Regex("""(?<!\p{L})жир""")
private val carbTitle = Regex("""(?<!\p{L})углевод""")

private data class DrinkRow(val protein: Double, val fat: Double, val carbs: Double?)

private fun drinkRow(text: String): DrinkRow? {
    val match = pair.matchEntire(text.trim().lowercase()) ?: return null
    val (protein, fat, rest) = match.destructured
    fun String.value() = replace(',', '.').toDouble()
    return DrinkRow(protein.value(), fat.value(), carbohydrate.matchEntire(rest)?.groupValues?.get(1)?.value())
}

internal fun confirmDrinkRow(
    raw: String, panel: String, label: ParsedLabel, read: () -> String,
): ParsedLabel {
    if (proteinTitle.findAll(raw).count() != 1 || fatTitle.findAll(raw).count() != 1 ||
        carbTitle.findAll(raw).count() > 1) return label
    val first = panel.lineSequence().mapNotNull(::drinkRow).singleOrNull() ?: return label
    val minimumEnergy = 4 * first.protein + 9 * first.fat
    val energy = requireNotNull(label.calories)
    if (first.protein <= 0 || first.fat <= 0 || minimumEnergy > energy * 1.08) return label
    val second = drinkRow(read()) ?: return label
    if (first.protein != second.protein || first.fat != second.fat) return label
    // Energy can veto a bad reading. Never derive a missing value or a decimal place from it.
    val carbs = first.carbs?.takeIf {
        it == second.carbs && kotlin.math.abs(minimumEnergy + 4 * it - energy) <= energy * .08
    }
    return label.copy(protein = first.protein, fat = first.fat, carbs = carbs)
}
