package com.niamniam.kbjy.scanner

import kotlin.math.abs

internal enum class PanelPass(val edge: Int, val sparse: Boolean) {
    BLOCK(1200, false), SPARSE(1600, true), WIDE(2000, true), SMALL(1200, true)
}

private val otherColumn = Regex("""порци|ломтик|суточн\p{L}*\s+норм|serving|slice|portion|per\s+100""")
private val units = Regex("""(?<![\d.,])100\s*(г|мл|g|ml)(?=сухого|п\s*родукта|[^\p{L}\d]|$)""")
private val otherWeight = Regex("""(?:ценност[ьи]|значения\))\s+(?:на\s+|в\s+)?(?!100(?![\d.,]))[\d.,]+\s*(?:г|мл)(?!\p{L})""")
private val product = Regex(
    """(?<!\p{L})(?:пищевой\s+ценности|средние\s+значения\)\s+в)\s+100\s*(г|мл)\s*""" +
        """(сухого\s+)?продукта[»"]?\s*:\s*(?=белки|жиры|углеводы|энергетическая)"""
)
private val averages = Regex("""\(средние\s+значения\)\s*:\s*(?=белки)""")
private val wrapped = Regex("""пищевая\s+ценность\s+в\s+100\s*(г|мл)\s*п\s*родукта\s*""" + averages.pattern)
private val shortTitle = Regex("""(?m)(?<!\p{L})ценность[ \t]+100[ \t]*(мл|г)[ \t]*продукта[ \t]*$""")
private val minerals = Regex("""витамин|кальций|минеральные\s+вещества""")
private val energyRow = Regex(
    """(?m)кдж\s*\(ккал\)[ \t|]+(\d{1,4})[ \t]*\((\d{1,3}(?:[.,]\d+)?)\)[ \t]*$"""
)

private fun String.basis() = if (this == "г" || this == "g") LabelBasis.PER_100_GRAMS else LabelBasis.PER_100_MILLILITERS

private fun ambiguous(vararg readings: String): Boolean {
    val bases = mutableSetOf<LabelBasis>()
    for (text in readings) {
        if (otherColumn.containsMatchIn(text) || otherWeight.containsMatchIn(text)) return true
        units.findAll(text).forEach { bases += it.groupValues[1].basis() }
    }
    return bases.size > 1
}

// A lost separator can leave four kcal digits and split the decimal kJ
// value into two words. Locate that pair only, without guessing either value.
internal val splitEnergy = Regex("""\(\s*калорийность\s*\)\s*[-—–:]\s*(\d{3,4})[ \t]+(\d)\s+кдж\s+\((\d{4})\s+ккал\)""")
private val decimalEnergy = Regex("""(\d{3,4}[.,]\d)\s*кдж\s*\((\d{3}[.,]\d)\s*ккал\)[.,]?""")

internal fun decimalEnergyRegion(words: List<TableLine>, w: Int, h: Int): TableLine? {
    val index = words.indexOfFirst { it.text.trim().equals("кдж", true) }
    if (index < 2 || index + 2 >= words.size) return null
    val unit = words[index]
    val start = words[index - 2]
    val end = words[index + 2]
    val height = unit.bottom - unit.top
    if (height < 12 || !end.text.trim().equals("ккал)", true) ||
        start.right > unit.left || unit.right > end.left || start.left < 0 || end.right > w ||
        start.top >= unit.bottom || end.top >= unit.bottom || minOf(start.bottom, end.bottom) <= unit.top) return null
    val pad = height / 7
    return TableLine("", maxOf(0, start.left - pad), maxOf(0, unit.top - height / 6),
        minOf(w, end.right + pad), minOf(h, unit.bottom + pad))
}

internal fun recoverDecimalEnergy(primary: String, raw: ParsedLabel, read: (Int) -> String): ParsedLabel? {
    if (raw.basis != LabelBasis.PER_100_GRAMS || raw.conflicts.isNotEmpty() || (raw.calories ?: 0.0) <= 1000) return null
    val text = primary.lowercase()
    if (ambiguous(text) || LabelParser.singleBasis(text) != raw.basis ||
        text.split("ккал").size != 2 || text.split("кдж").size != 2) return null
    val parts = splitEnergy.find(text)?.groupValues ?: return null
    if (parts[3].toDouble() != raw.calories) return null
    fun pair(percent: Int) = decimalEnergy.matchEntire(read(percent).trim().lowercase().replace(',', '.'))?.groupValues?.drop(1)
    val first = pair(140) ?: return null
    if (first[0].replace(".", "") != parts[1] + parts[2] || first[1].replace(".", "") != parts[3] ||
        first[0].toDouble() / first[1].toDouble() !in 3.9..4.4 || pair(180) != first) return null
    return raw.copy(calories = first[1].toDouble())
}

// On a patterned background the row names and the decimal amounts can
// survive different passes. Only use the total between protein and sucrose.
private val productTitle = Regex("""пищевая\s+ценность\s+100\s*г\s+продукта\s*:""")
private val sugarRows = Regex(
    """(?m)^[ \t]*белок(?:[ \t]*\||(?:[ \t]+[а-я]{1,3}){0,2})\s+(\d{1,2}[.,]\d)\s*г\s+""" +
        """([а-яё]{5,12})[ \t]+(\d{1,2}[.,]\d)\s*г\s+""" +
        """в\s+т[. ]*[чм]\.?\s+сахарозы\s+(\d{1,2}[.,]\d)\s*г\.?\s+""" +
        """энергетическая ценность[^\d\n]*\n[^\d\n]*(\d{1,3})\s+ккал(?![\p{L}\d])"""
)
private val namedTotal = Regex("""(?m)^\s*углеводы[ \t]+(?:е[ \t]+)?(\d{1,2}[.,]\d)(?![\d.,])""")

internal fun recoverSugarRows(primary: String, read: (Int) -> String): ParsedLabel? {
    val text = primary.lowercase()
    if (!text.contains("сахарозы") || !text.contains("пищевая ценность 100") ||
        !text.contains("белок") || !text.contains("энергетическая ценность") ||
        ambiguous(text) || text.split("сахарозы").size != 2 || text.split("ккал").size > 2 ||
        (LabelParser.hasBasisHeader(text) && LabelParser.singleBasis(text) != LabelBasis.PER_100_GRAMS)) return null
    fun String.amount() = replace(',', '.').toDouble()
    fun rows(input: String, confirmTitle: Boolean = true): List<Double>? {
        val heading = productTitle.findAll(input).singleOrNull()
        if (confirmTitle && heading == null) return null
        if ((confirmTitle || LabelParser.hasBasisHeader(input)) && LabelParser.singleBasis(input) != LabelBasis.PER_100_GRAMS) return null
        if (ambiguous(input) ||
            input.split("ккал").size != 2 || input.split("сахарозы").size != 2 ||
            input.split("белок").size != 2 || input.split("углеводы").size > 2) return null
        val match = sugarRows.find(input, heading?.range?.last?.plus(1) ?: 0) ?: return null
        val parts = match.groupValues
        if ("углеводы" in input && parts[2] != "углеводы") return null
        return listOf(parts[1].amount(), parts[3].amount(), parts[4].amount(), parts[5].amount())
    }
    val first = read(1300).lowercase()
    val values = rows(first) ?: return null
    val second = read(1000).lowercase()
    if (values != rows(second)) return null
    val (protein, total, sugar, energy) = values
    if (sugar >= total || total + protein > 100 || (protein + total) * 4 > energy * 1.08) return null
    // A wrapped parenthesis belongs to the same energy heading.
    val joined = text.replace("энергетическая ценность\n(калорийность)", "энергетическая ценность (калорийность)")
    val originals = LabelParser.parseConfirmedRows(joined, LabelBasis.PER_100_GRAMS)
    if (originals.conflicts.isNotEmpty() || (originals.carbs != null && originals.carbs != total) ||
        (originals.protein != null && originals.protein != protein) ||
        (originals.calories != null && originals.calories != energy)) return null
    val stated = Regex("""(белок|сахарозы)\s+(\d+(?:[.,]\d+)?)\s*г(?!\p{L})""")
    for ((name, value) in stated.findAll(text).map { it.destructured }) {
        val expected = if (name == "белок") protein else sugar
        if (value.amount() != expected) return null
    }
    val labels = listOf(text, first, second).flatMap { namedTotal.findAll(it).toList() }
    if (labels.isEmpty()) {
        if (text.contains("углеводы") || first.contains("углеводы") || second.contains("углеводы")) return null
        val retry = read(1020).lowercase()
        if (rows(retry, confirmTitle = false) != values ||
            namedTotal.findAll(retry).singleOrNull()?.groupValues?.get(1)?.amount() != total) return null
    } else if (labels.any { it.groupValues[1].amount() != total }) return null
    return ParsedLabel(LabelBasis.PER_100_GRAMS, energy, protein, null, total)
}

private data class EnergyPair(val kj: Int, val kcal: Double)

internal fun hasPalePanelHeading(primary: String): Boolean {
    val text = primary.lowercase()
    return shortTitle.findAll(text).singleOrNull()?.groupValues?.get(1) == "г" &&
        LabelParser.singleBasis(text) == LabelBasis.PER_100_GRAMS && !ambiguous(text) &&
        !text.contains("ккал") && !text.contains("кдж")
}

private val paleEnergy = Regex("""(\d{1,4}(?:[.,]\d{1,2})?)\s*кдж\s*\((\d{1,3}(?:[.,]\d{1,2})?)\s*ккал\)""")
private val paleGrams = Regex("""(\d{1,2}[.,]\d{1,2})\s*г""")

private val splitProtein = Regex("""(\d{1,2}[.,]\d)\s*г""")

internal fun confirmPalePanel(
    first: String, second: String, name: (Int) -> String, amount: (Int, Int) -> String,
): ParsedLabel? {
    fun energy(text: String) = paleEnergy.matchEntire(text.trim().lowercase())?.groupValues
        ?.drop(1)?.map { it.replace(',', '.').toDouble() }
    val pair = energy(first) ?: return null
    if (pair != energy(second) || pair[0] / pair[1] !in 3.9..4.4) return null
    fun grams(row: Int, expected: String): Double? {
        if (name(row).trim(' ', '|', '\'', '.').lowercase() != expected) return null
        val pattern = if (row == 0) splitProtein else paleGrams
        fun value(scale: Int) = pattern.matchEntire(amount(row, scale).trim().lowercase())
            ?.groupValues?.get(1)?.replace(',', '.')?.toDouble()
        val scale = if (row == 0) 9 else 11
        val number = value(scale) ?: return null
        return number.takeIf { it == value(scale + 2) }
    }
    val fat = grams(1, "жиры")
    val carbs = grams(2, "углеводы")
    val label = ParsedLabel(LabelBasis.PER_100_GRAMS, pair[1], null, null, null)
    if ((fat ?: 0.0) + (carbs ?: 0.0) > 100) return label
    val protein = if (fat != null && carbs != null) {
        grams(0, "белки")?.takeIf { it + fat + carbs <= 100 }
    } else null
    return label.copy(protein = protein, fat = fat, carbs = carbs)
}

private fun String.energyPair(pattern: Regex = printedEnergyPair): EnergyPair? {
    if (split("ккал").size != 2) return null
    val match = pattern.findAll(this).singleOrNull() ?: return null
    val pair = EnergyPair(match.groupValues[1].toInt(), match.groupValues[2].replace(',', '.').toDouble())
    return pair.takeIf { it.kj / it.kcal in 3.9..4.4 }
}

// Missing titles cannot be repaired using a net weight or an estimate from the nutrients.
// Compare two readings of the same layout. Keep the title alone if the energy is uncertain.
internal fun recoverProductPanel(primary: String, reduced: String, read: (PanelPass) -> String): ParsedLabel? {
    val text = primary.lowercase()
    val small = reduced.lowercase()
    if (ambiguous(text, small) || LabelParser.hasBasisHeader(small)) return null
    val direct = product.findAll(text).singleOrNull()
    val averageTitle = averages.findAll(text).singleOrNull()
    val truncated = shortTitle.findAll(text).singleOrNull()
    if (direct != null) {
        val retry = read(PanelPass.BLOCK).lowercase()
        if (ambiguous(text, retry)) return null
        val other = product.findAll(retry).singleOrNull() ?: return null
        if (direct.groupValues.drop(1) != other.groupValues.drop(1)) return null
        return compareRows(direct.groupValues[1].basis(), text.energyPair(),
            text.substring(direct.range.last + 1), retry.substring(other.range.last + 1))
    }
    if (truncated != null && minerals.containsMatchIn(text)) {
        val retry = read(PanelPass.SPARSE).lowercase()
        val unit = truncated.groupValues[1]
        if (ambiguous(text, retry) || shortTitle.findAll(retry).singleOrNull()?.groupValues?.get(1) != unit) return null
        val blank = ParsedLabel(unit.basis(), null, null, null, null)
        val energy = retry.energyPair(energyRow) ?: return blank
        val check = read(PanelPass.SMALL).lowercase()
        return if (!ambiguous(text, check) && check.energyPair(energyRow) == energy) blank.copy(calories = energy.kcal)
            else blank
    }
    if (averageTitle == null) return null
    val pair = text.energyPair() ?: return null
    val first = read(PanelPass.SPARSE).lowercase()
    val a = wrapped.findAll(first).singleOrNull() ?: return null
    if (ambiguous(text, small, first)) return null
    val second = read(PanelPass.WIDE).lowercase()
    val b = wrapped.findAll(second).singleOrNull() ?: return null
    if (ambiguous(first, second)) return null
    return compareRows(a.groupValues[1].basis(), pair, first.substring(a.range.last + 1),
        second.substring(b.range.last + 1), text.substring(averageTitle.range.last + 1))
}

private fun compareRows(
    basis: LabelBasis, pair: EnergyPair?, left: String, right: String, originalRows: String? = null,
): ParsedLabel {
    val blank = ParsedLabel(basis, null, null, null, null)
    if (pair == null || left.energyPair() != pair || right.energyPair() != pair) return blank
    val x = LabelParser.parseConfirmedRows(left, basis)
    val y = LabelParser.parseConfirmedRows(right, basis)
    fun agreed(value: Double?, repeat: Double?) = value?.takeIf { it == repeat && it in 0.0..100.0 }
    val result = blank.copy(calories = pair.kcal, protein = agreed(x.protein, y.protein),
        fat = agreed(x.fat, y.fat), carbs = agreed(x.carbs, y.carbs))
    val minimum = 4 * ((result.protein ?: 0.0) + (result.carbs ?: 0.0)) + 9 * (result.fat ?: 0.0)
    if (minimum > pair.kcal * 1.08) return blank.copy(calories = pair.kcal)
    if (originalRows != null) {
        val original = LabelParser.parseConfirmedRows(originalRows, basis)
        // A wrapped energy title can look like two headings. The unique kJ/kcal pair
        // already matched in all three readings. Macro conflicts still veto autofill.
        if (original.conflicts.any { it != LabelField.CALORIES } ||
            result.protein == null || result.protein != original.protein ||
            result.fat == null || result.fat != original.fat || result.carbs == null ||
            (original.carbs != null && original.carbs != result.carbs) || abs(minimum - pair.kcal) > pair.kcal * .08) {
            return blank.copy(calories = pair.kcal)
        }
    }
    return result
}
