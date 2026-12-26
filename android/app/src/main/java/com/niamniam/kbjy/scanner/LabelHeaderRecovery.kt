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
