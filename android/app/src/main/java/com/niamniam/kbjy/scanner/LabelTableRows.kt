package com.niamniam.kbjy.scanner

import kotlin.math.abs

private const val printedNumber = """(\d{1,4}(?:[.,]\d{1,3})?)"""
private const val separatedValue = """\s*[-—–:]\s*""" + printedNumber
private val sharedGrams = Regex(
    """(?<![\p{L}\d.,])100\s*г\s*продукта\s*,\s*г\s*:\s*""" +
        """белки$separatedValue\s*;\s*жиры$separatedValue\s*;\s*углеводы$separatedValue""" +
        """(?=[ \t]*(?:;[ \t]*\p{L}|\.(?:\s+\p{L}|$)|$))"""
)
private val bracketedEnergy = Regex(
    """(?m)^[ \t_|]*(?:энергетическая[ \t]+ценность|\(калорийность\))[ \t]*,[ \t]*""" +
        """кдж[ \t]*\(ккал\)[ \t|:]+$printedNumber[ \t]*\($printedNumber\)[ \t]*\.?[ \t]*$"""
)

// Expand only the printed unit, so the usual duplicate and conflict checks still apply.
internal fun expandRowUnits(text: String, basis: LabelBasis): String = sharedGrams.replace(text) { match ->
    val (protein, fat, carbs) = match.destructured
    if (basis != LabelBasis.PER_100_GRAMS || protein.number() + fat.number() + carbs.number() > 100) match.value
    else "100 г продукта, г: белки $protein г; жиры $fat г; углеводы $carbs г"
}.let { rows ->
    bracketedEnergy.replace(rows) { match ->
        val (kj, kcal) = match.destructured
        // Check the order and magnitude, never infer a missing number by conversion.
        if (kj.number() / kcal.number() in 3.9..4.4) "энергия $kcal ккал" else match.value
    }
}

private const val gap = """(?:[ \t]*[|;][ \t]*|[ \t]+)"""
private const val name = """(белки|жиры|углеводы|protein|fat|carbohydrates?|carbs)"""
private const val amount = """(\d+(?:[.,]\d+)?[ \t]*[гg])"""
private val horizontalMacros = Regex(
    """(?m)^[ \t]*$name$gap$name$gap$name[ \t]*\r?\n[ \t]*$amount$gap$amount$gap$amount[ \t]*$"""
)

// Only join two complete adjacent lines. A blank cell must not move the other values left.
internal fun alignMacroRows(text: String): String = horizontalMacros.replace(text) { match ->
    val cells = match.groupValues
    val keys = (1..3).map {
        when (cells[it]) {
            "белки", "protein" -> LabelField.PROTEIN
            "жиры", "fat" -> LabelField.FAT
            else -> LabelField.CARBS
        }
    }
    if (keys.distinct().size != 3) match.value
    else (1..3).joinToString("\n") { cells[it] + " " + cells[it + 3] }
}

private val splitColumns = Regex(
    """(?m)^[ \t]*valeurs nutritionnelles\s*\|\s*pour\s*\|\s*portion\s+moyennes\s+100\s*g\s*\|\s*""" +
        """(\d+(?:[.,]\d+)?)[ \t]*(g?)[ \t]*\r?\n\s*(\d+)\s*kcal\s*\|\s*(\d+)\s*kcal[ \t]*$"""
)
private val horizontalEnergy = Regex(
    """(?m)^[ \t]*pour[ \t]+100[ \t]*g\s+[\[|( ]*(?:\d+[.,]?\d*\s*k[j})]\s*/\s*)?(\d+)\s*kcal\b([^\n]*)"""
)
private val germanBasis = Regex("""\bn[aä]hrwerte\b(?:\s+[\p{L}|])?\s+pro\s*100\s*g\b""")
private val otherColumn = Regex("""\b(?:portion|tranche|serving|slice)\b|100\s*(?:ml|мл)\b|порци""")
private val namedEnergy = Regex("""(?m)^.*\b(?:energy|brennwert|valeur [ée]nerg[ée]tique)\b[^\n]*?(?<![\p{L}\d.,/-])(\d+(?:[.,]\d+)?)\s*kcal\b""")
private val rowGrams = Regex("""^[^\d<>%\n]*?(\d+(?:[.,]\d+)?)\s*g[ .]*$""")
private val proteinTitle = Regex("""^(?:eiwei[ßb]|protein)(?!\p{L})""")
private val fatTitle = Regex("""^(?:fett|fat)\b""")
private val carbsTitle = Regex("""^(?:kohlenhydrate|carbohydrate[s]?|carbs)\b""")

private data class TableReading(
    val layout: HeaderPass,
    val calories: Double,
    val portion: Double? = null,
    val hasGramUnit: Boolean = false,
    val protein: Double? = null,
    val fat: Double? = null,
    val carbs: Double? = null,
)

private fun String.number() = replace(',', '.').toDouble()

private fun tableReading(raw: String): TableReading? {
    val text = raw.lowercase()
    val kcalCount = Regex("""\bkcal\b|(?<=\d)kcal\b""").findAll(text).count()
    splitColumns.findAll(text).singleOrNull()?.let { match ->
        val (_, weight, unit, kcal, serving) = match.groupValues
        val grams = weight.number()
        val energy = kcal.number()
        if (kcalCount != 2 || grams <= 0 || energy <= 0 || serving.number() <= 0 ||
            !grams.isFinite() || !energy.isFinite() || !serving.number().isFinite() ||
            abs(energy * grams / 100 - serving.number()) > 1.0) return null
        return TableReading(HeaderPass.ENGLISH_BLOCK, energy, grams, unit == "g")
    }
    if ("valeurs nutritionnelles" in text && Regex("""\b[ée]nergie\b""").containsMatchIn(text)) {
        val match = horizontalEnergy.findAll(text).singleOrNull() ?: return null
        if ("kcal" in match.groupValues[2]) return null
        return TableReading(HeaderPass.ENGLISH_SPARSE, match.groupValues[1].number())
    }
    if (!germanBasis.containsMatchIn(text) || kcalCount != 1 || otherColumn.containsMatchIn(text)) return null
    val energy = namedEnergy.find(text)?.groupValues?.get(1)?.number() ?: return null
    val lines = text.lines().map(String::trim)
    fun grams(title: Regex): Double? {
        val row = lines.singleOrNull { title.containsMatchIn(it) } ?: return null
        return rowGrams.matchEntire(row)?.groupValues?.get(1)?.number()?.takeIf { it > 0 && it <= 100 }
    }
    return TableReading(HeaderPass.ENGLISH_BLOCK, energy,
        protein = grams(proteinTitle), fat = grams(fatTitle), carbs = grams(carbsTitle))
}

// The header is already resolved. Read the same layout again before importing any value.
// Portion arithmetic is a rejection test only. Never calculate a missing amount.
internal fun ParsedLabel.confirmTableRows(text: String, read: (HeaderPass) -> String): ParsedLabel {
    if (basis != LabelBasis.PER_100_GRAMS || conflicts.isNotEmpty() ||
        listOf(calories, protein, fat, carbs).any { it != null }) return this
    val a = tableReading(text) ?: return this
    val b = tableReading(read(a.layout)) ?: return this
    if (a.layout != b.layout || a.calories != b.calories || !a.calories.isFinite() || a.calories <= 0 ||
        a.portion != b.portion) return this
    if (a.portion != null && !a.hasGramUnit && !b.hasGramUnit) return this
    return copy(calories = a.calories, protein = a.protein?.takeIf { it == b.protein },
        fat = a.fat?.takeIf { it == b.fat }, carbs = a.carbs?.takeIf { it == b.carbs })
}

// A trailing 9 may be a genuine decimal digit. Only use amounts printed with
// a gram unit on two enlarged readings of the same single-column table.
private val damagedGram = Regex("""^[^\d<>%\n]*?(\d{1,3}[.,]\d9?)$""")

private fun String.ambiguousAmounts(): List<String>? {
    val rows = lowercase().lines().map(String::trim)
    return listOf(fatTitle, proteinTitle).map { title ->
        val row = rows.singleOrNull { title.containsMatchIn(it) } ?: return null
        damagedGram.matchEntire(row)?.groupValues?.get(1)?.replace(',', '.') ?: return null
    }
}

internal fun ParsedLabel.retryMissingUnits(primary: String, repeated: String, read: (Int) -> String): ParsedLabel {
    if (basis != LabelBasis.PER_100_GRAMS || calories == null || carbs == null ||
        fat != null || protein != null || conflicts.isNotEmpty()) return this
    val original = primary.ambiguousAmounts() ?: return this
    val retry = repeated.ambiguousAmounts() ?: return this
    if (original.none { it.endsWith('9') }) return this
    fun verified(width: Int): TableReading? {
        val candidate = tableReading(read(width)) ?: return null
        if (candidate.calories != calories || candidate.carbs != carbs ||
            candidate.fat == null || candidate.protein == null) return null
        for ((i, amount) in listOf(candidate.fat, candidate.protein).withIndex()) {
            if (listOf(original[i], retry[i]).any { it != amount.toString() && it != amount.toString() + "9" }) return null
        }
        return candidate
    }
    val first = verified(2000) ?: return this
    if (verified(2200) != first) return this
    return copy(fat = first.fat, protein = first.protein)
}
