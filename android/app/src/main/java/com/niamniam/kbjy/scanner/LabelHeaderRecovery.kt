package com.niamniam.kbjy.scanner

internal enum class HeaderPass { RUSSIAN_SPARSE, ENGLISH_BLOCK, ENGLISH_AUTO, ENGLISH_SPARSE }

private val russianTitle = Regex("""пищевая\s+ценность""")
private val russianProduct = Regex("""(?:ценность|значения\))\s+100\s*(г|мл)\s*продукта\s*:\s*(?:белк|жир|углевод)""")
private val nutritionTable = Regex("""\bvaleurs\s+nutritionnelles\b""")
private val latinTitle = Regex("""\bn[aä]hrwerte\b|\bpour\s+1\S{2,5}\s+de\s+produit\s+[ée]goutt""")
private val foreignBasis = Regex(
    """(?:\bn[aä]hrwerte\b(?:\s+[\p{L}|])?\s+pro|\bwarto[sś][cć]\s+od[zż]ywcza\s+na|""" +
        """\bvaleurs\s+nutritionnelles\s+(?:moyennes\s+pour\s*:?|\|\s*pour\s*\|\s*portion\s+moyennes))\s*100\s*(g|ml)\b"""
)
private val frenchRow = Regex("""(?m)^[ \t]*pour[ \t]+100[ \t]*(g|ml)\b(?=[ \t]+(?:de produit [ée]goutt|[^\n]*\bk?j\b|[^\n]*\d\s*kcal))""")
private val calorieToken = Regex("""(?<![\p{L}\d.,])(\d+(?:[.,]\d+)?)\s*kcal\b""")
private val additionalColumn = Regex("""\b(?:portion|tranche|serving|slice)\b|порци""")

// Polish drink labels may place the serving volume twice: above the serving
// values and above the reference percentages. Keep the percent out of kcal.
private fun drinkColumns(serving: String) = Regex(
    """(?m)^[ \t]*warto[^\s\d]*[ \t]+$serving[ \t]+%[ \t]*rws\*?[ \t]*\r?\n""" +
        """[ \t]*od\p{L}+[ \t]+w[ \t]*100[ \t]*ml[ \t]+(\d{1,4})[ \t]*ml""" +
        """[ \t]+$serving[ \t]+(\d{1,4})[ \t]*ml[ \t]*$"""
)
private val printedServing = drinkColumns("""w[ \t]*(?:por\p{L}+|рог)""")
// Downscaling may break the words "w porcji". Still check both volumes and
// the complete energy row, with legible headings required on the other two reads.
private val reducedServing = drinkColumns("""[\p{L}\\! \t]{3,12}""")
private val drinkEnergy = Regex(
    """(?m)^[ \t]*warto[^\s\d]*[ \t]+(\d{1,4})[ \t]*k[j})]?[ \t]+(\d{1,4})[ \t]*k[j})]?\s+""" +
        """energetyczna[ \t]+(\d{1,4})[ \t]*kcal[ \t]+(\d{1,4})[ \t]*kcal[ \t]+\d{1,3}[ \t]*%[ \t]*$"""
)

private data class DrinkEnergy(val volume: Int, val kj: Int, val servingKj: Int, val kcal: Int, val servingKcal: Int)

internal fun drinkServingVolume(text: String): Int? = drinkEnergyReading(text.lowercase())?.volume

private fun drinkEnergyReading(text: String, columns: Regex = printedServing): DrinkEnergy? {
    val header = columns.findAll(text).singleOrNull() ?: return null
    if (calorieToken.findAll(text).count() != 2 || LabelParser.hasBasisHeader(text) || printedHeaders(text).isNotEmpty()) return null
    val volume = header.groupValues[1].toInt()
    if (volume <= 0 || volume != header.groupValues[2].toInt()) return null
    val row = drinkEnergy.findAll(text).singleOrNull() ?: return null
    if (row.range.first <= header.range.last) return null
    val (kj, servingKj, kcal, servingKcal) = row.groupValues.drop(1).map { it.toInt() }
    if (kj.toDouble() / kcal !in 3.9..4.4 || servingKj.toDouble() / servingKcal !in 3.9..4.4) return null
    if (!servingAgrees(listOf(kcal.toDouble(), servingKcal.toDouble()), 0, volume / 100.0, LabelField.CALORIES)) return null
    return DrinkEnergy(volume, kj, servingKj, kcal, servingKcal)
}

private fun printedHeaders(text: String): Set<LabelBasis> = buildSet {
    fun collect(pattern: Regex) {
        for (match in pattern.findAll(text)) {
            add(when (match.groupValues[1]) {
                "ml", "мл" -> LabelBasis.PER_100_MILLILITERS
                else -> LabelBasis.PER_100_GRAMS
            })
        }
    }
    collect(russianProduct)
    collect(foreignBasis)
    if (nutritionTable.containsMatchIn(text) || latinTitle.containsMatchIn(text)) collect(frenchRow)
}

// This pass can recover a heading, never the macro rows. A missing decimal or a second
// column cannot be repaired by borrowing values from the incomplete full-frame reading.
internal fun recoverLabelHeader(primary: String, reduced: String, read: (HeaderPass) -> String): ParsedLabel? {
    val inputs = listOf(primary.lowercase(), reduced.lowercase()).distinct()
    if (inputs.any(LabelParser::hasBasisHeader)) return null
    drinkEnergyReading(inputs.first())?.let { drink ->
        if (inputs.drop(1).any { drinkEnergyReading(it, reducedServing) != drink }) return null
        if (drinkEnergyReading(read(HeaderPass.ENGLISH_BLOCK).lowercase()) != drink) return null
        return ParsedLabel(LabelBasis.PER_100_MILLILITERS, drink.kcal.toDouble(), null, null, null)
    }
    val known = inputs.flatMap(::printedHeaders).toSet()
    if (known.isNotEmpty()) return known.singleOrNull()?.let { ParsedLabel(it, null, null, null, null) }

    val pass = when {
        inputs.any(russianTitle::containsMatchIn) -> HeaderPass.RUSSIAN_SPARSE
        inputs.any(latinTitle::containsMatchIn) -> HeaderPass.ENGLISH_BLOCK
        inputs.any(nutritionTable::containsMatchIn) -> HeaderPass.ENGLISH_AUTO
        else -> return null
    }
    val retry = read(pass).lowercase()
    val basis = if (pass == HeaderPass.RUSSIAN_SPARSE) {
        if (!russianTitle.containsMatchIn(retry)) return null
        LabelParser.singleBasis(retry)?.takeUnless { it == LabelBasis.PER_SERVING }
    } else {
        if (LabelParser.hasBasisHeader(retry)) return null
        printedHeaders(retry).singleOrNull()
    } ?: return null

    fun energy(text: String): Double? {
        if (additionalColumn.containsMatchIn(text)) return null
        return calorieToken.findAll(text).singleOrNull()?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
    }
    val calories = if (pass == HeaderPass.ENGLISH_BLOCK) {
        energy(retry)?.takeIf { value -> value > 0 && inputs.all { energy(it) == value } }
    } else null
    return ParsedLabel(basis, calories, null, null, null)
}
