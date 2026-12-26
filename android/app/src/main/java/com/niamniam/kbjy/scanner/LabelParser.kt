package com.niamniam.kbjy.scanner

import java.util.Locale

enum class LabelBasis { PER_100_GRAMS, PER_100_MILLILITERS, PER_SERVING }

data class ParsedLabel(
    val basis: LabelBasis?,
    val calories: Double?,
    val protein: Double?,
    val fat: Double?,
    val carbs: Double?,
    val conflicts: Set<LabelField> = emptySet(),
)

object LabelParser {
    // Keep an OCR letter attached to a printed column divider, but never read "pepper" as "per".
    private const val start = """(?:(?<![\p{L}\d])|(?<=[|_—–-][a-zа-я]))"""
    private const val end = """(?![\p{L}\d])"""
    private const val nutrition = """(?:пищевая\s+ценность(?:\s*\(средние\s+значения\))?|nutrition(?:al)?\s+information)"""
    private const val perHundred = start +
        """(?:(?:на|per)\s*:?|""" + nutrition + """\s*[*:]?(?:\s+в)?)\s*100\s*"""
    // A damaged Russian heading can precede a separate English serving panel.
    // Require both the product and a nutrient so a package weight cannot start a table.
    private const val productBasis = start + """ценности\s+в\s+100\s*"""
    private const val productRow = """\s*продукта\s*:\s*(?=(?:энергетическая|белки|жиры|углеводы)$end)"""
    private val basisPatterns = listOf(
        LabelBasis.PER_100_GRAMS to Regex(
            perHundred + """(?:г(?:продукта|рамм(?:ов)?)?|g(?:rams?)?)""" + end +
                """|(?<![\p{L}\d.,])100\s*г\s*продукта\s+содерж""" +
                "|" + productBasis + "г" + productRow,
        ),
        LabelBasis.PER_100_MILLILITERS to Regex(
            perHundred + """(?:мл|миллилитров|ml|millilit(?:ers|res))""" + end +
                "|" + productBasis + "мл" + productRow,
        ),
        LabelBasis.PER_SERVING to Regex(
            start + """(?:на\s+(?:(?:1|одну)\s+)?порцию|на\s+ломтик|в\s+одной\s+порции|per\s+(?:1\s+)?(?:serving|slice))""" + end,
        ),
    )
    private val columnGap = Regex(
        """[\p{Zs}\t|:/_—–-]*(?:\(?[\p{Zs}\t]*\d+(?:[.,]\d+)?[\p{Zs}\t]*(?:мл|ml|г|g)[\p{Zs}\t]*\)?[\p{Zs}\t|:/_—–-]*)?"""
    )
    // A printed divider can add one stray OCR character attached to the next heading.
    private val dividerNoise = Regex("""([|_—–-])[a-zа-я]$""")

    // A second bilingual unit without a legible amount still marks a separate column.
    private val bilingualGram = Regex("""[гg][ \t]*/[ \t]*[гgr](?!\p{L})""")

    // A damaged decimal separator must not turn the fractional part into a separate nutrient.
    private val brokenDecimal = Regex("""\d[ \t]*[.,/]?[ \t]*$""")
    // A damaged first letter is recoverable only when the line also has an explicit kJ/kcal pair.
    private val energyTitle = Regex(
        """энерг|калори|energy|^\s*calories\b|(?<!\p{L})\p{L}нергетическая[ \t]+ценность(?=[^\n]*\d\s*кдж\s*/\s*\d+(?:[.,]\d+)?\s*ккал(?!\p{L}))"""
    )
    private val usCalories = Regex("""(?m)^[ \t]*calories\s+(\d+(?:[.,]\d+)?)[ \t]*$""")
    private val wrappedEnergyTitle = Regex("""энергетическая[ \t]*\r?\n[ \t]*ценность""")
    // Bilingual labels may wrap a kJ / kcal pair at the slash and repeat the energy heading.
    private val splitEnergyPair = Regex(
        """((?:энерг|energy)[^\r\n]*\d[ \t]*(?:kj|кдж)(?:[ \t]*\((?:kj|кдж)\))?[ \t]*/)[ \t]*\r?\n""" +
            """(?=[ \t|—–-]*(?:\p{L}[ \t]+)?\p{L}*(?:калорийность|calories)[ \t]+\d+(?:[.,]\d+)?[ \t]*(?:ккал|kcal)(?!\p{L}))"""
    )
    private val continuedEnergy = Regex(
        """(энергетическая[ \t]+ценность(?:[ \t]*\(калорийность\))?)[ \t]*[-—–:]?[ \t]*\r?\n(?=[ \t|а_]*\d+(?:[.,]\d+)?\s*(?:кдж|ккал))"""
    )
    private val fatSubtype = Regex("""\b(?:(?:mono|poly)?unsaturated|saturated|trans)\s*fat\b""")

    internal fun hasBasisHeader(text: String): Boolean {
        val normalized = text.lowercase(Locale.ROOT)
        return basisPatterns.any { (_, pattern) -> pattern.containsMatchIn(normalized) }
    }

    internal fun singleBasis(text: String): LabelBasis? =
        findColumn(text.lowercase(Locale.ROOT))?.takeIf { it.count == 1 }?.basis

    fun parse(text: String): ParsedLabel = parse(text, allowRussianGramLookalike = false)

    internal fun parse(text: String, allowRussianGramLookalike: Boolean): ParsedLabel {
        val normalized = text.lowercase(Locale.ROOT)
        val column = findColumn(normalized) ?: return ParsedLabel(null, null, null, null, null,
            if (hasBasisHeader(normalized)) setOf(LabelField.BASIS) else emptySet())
        val conflicts = mutableSetOf<LabelField>()

        // A single printed line may contain several nutrients. Restrict each number to its own field.
        val rows = if (column.basis == LabelBasis.PER_SERVING && "nutrition facts" in normalized) {
            normalized.replace(usCalories, "calories $1 kcal")
        } else normalized
        val aligned = if (column.count == 1) expandRowUnits(alignMacroRows(rows), column.basis) else rows
        val lines = aligned.replace(wrappedEnergyTitle, "энергетическая ценность")
            .replace(splitEnergyPair, "$1 ")
            .replace(continuedEnergy, "$1 ")
            .replace(fatSubtype, "\n")
            .split(Regex("""\r?\n|(?<![а-яёa-z])(?=белк|жир|углевод|пищевые\s+волокна|protein|fat\b|carbohydrate|carbs\b)"""))
        fun findValue(field: LabelField, names: Regex, unit: Regex): Double? {
            val matching = lines.mapNotNull { line ->
                names.find(line)?.let { line.substring(it.range.last + 1) }
            }
            if (matching.size > 1) conflicts += field
            if (matching.size != 1) return null
            val row = matching.single()
            val matches = unit.findAll(row).toList()
            val missingAmount = field != LabelField.CALORIES && bilingualGram.findAll(row).any { marker ->
                matches.none { it.range.last == marker.range.first }
            }
            if (missingAmount || matches.any { brokenDecimal.containsMatchIn(row.take(it.range.first)) }) {
                conflicts += field
                return null
            }
            val values = matches.map { it.groupValues[1].replace(',', '.').toDoubleOrNull() }
            if (values.size != column.count) {
                if (values.isNotEmpty()) conflicts += field
                return null
            }
            return values[column.index]?.takeIf(Double::isFinite)
        }

        val gramUnit = if (allowRussianGramLookalike) "г|g|r" else "г|g"
        val grams = Regex("""(?<![\p{L}\d.,-])(\d+(?:[.,]\d+)?)\s*(?:$gramUnit)(?![а-яa-z])""")
        val kcal = Regex("""(?<![\p{L}\d.,-])(\d+(?:[.,]\d+)?)\s*(?:ккал|kcal)(?![а-яa-z])""")
        return ParsedLabel(
            basis = column.basis,
            calories = findValue(LabelField.CALORIES, energyTitle, kcal),
            protein = findValue(LabelField.PROTEIN, Regex("""белк|protein"""), grams),
            fat = findValue(LabelField.FAT, Regex("""жир|(?<![a-z])fat(?![a-z])"""), grams),
            carbs = findValue(LabelField.CARBS, Regex("""углевод|carbohydrate|carbs"""), grams),
            conflicts = conflicts.toSet(),
        )
    }

    private data class Column(val basis: LabelBasis, val index: Int, val count: Int)

    private fun findColumn(text: String): Column? {
        val headers = basisPatterns.flatMap { (basis, pattern) ->
            pattern.findAll(text).map { basis to it.range }.toList()
        }.sortedBy { it.second.first }
        val bases = headers.map { it.first }.distinct()
        bases.singleOrNull()?.let { return Column(it, index = 0, count = 1) }
        if (headers.size != 2 || LabelBasis.PER_SERVING !in bases) return null
        val headerText = text.substring(headers.first().second.first, headers.last().second.last + 1)
        if (headerText.lines().size != 1) return null
        val gap = text.substring(headers.first().second.last + 1, headers.last().second.first)
        if (!columnGap.matches(gap.replace(dividerNoise, "$1"))) return null
        val per100 = bases.single { it != LabelBasis.PER_SERVING }
        return Column(per100, index = bases.indexOf(per100), count = 2)
    }
}
