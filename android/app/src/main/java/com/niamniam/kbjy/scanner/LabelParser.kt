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
    private val basisPatterns = listOf(
        LabelBasis.PER_100_GRAMS to Regex(
            """(?:(?<!\p{L})на|per)\s*100\s*(?:г|g)(?![а-яa-z])|пищевая\s+ценность\s+(?:в\s+)?100\s*г(?:\s*продукта)?(?!\p{L})|(?<![\d.,])100\s*г\s*продукта\s+содерж""",
        ),
        LabelBasis.PER_100_MILLILITERS to Regex("""(?:(?<!\p{L})на|per|пищевая\s+ценность\s+(?:в\s+)?)\s*100\s*(?:мл|ml)(?!\p{L})"""),
        LabelBasis.PER_SERVING to Regex("""(?:(?<!\p{L})на\s+порци\p{L}*|per\s+serving)"""),
    )
    private val columnGap = Regex(
        """[\p{Zs}\t|:/_—–-]*(?:\(?[\p{Zs}\t]*\d+(?:[.,]\d+)?[\p{Zs}\t]*(?:мл|ml|г|g)[\p{Zs}\t]*\)?[\p{Zs}\t|:/_—–-]*)?"""
    )
    // A printed divider can add one stray OCR character attached to the next heading.
    private val dividerNoise = Regex("""([|_—–-])[a-zа-я]$""")

    private val usCalories = Regex("""(?m)^[ \t]*calories\s+(\d+(?:[.,]\d+)?)[ \t]*$""")
    private val continuedEnergy = Regex(
        """(энергетическая[ \t]+ценность(?:[ \t]*\(калорийность\))?)[ \t]*\r?\n(?=[ \t|а]*\d+(?:[.,]\d+)?\s*(?:кдж|ккал))"""
    )
    private val fatSubtype = Regex("""\b(?:(?:mono|poly)?unsaturated|saturated|trans)\s*fat\b""")

    internal fun hasBasisHeader(text: String): Boolean {
        val normalized = text.lowercase(Locale.ROOT)
        return basisPatterns.any { (_, pattern) -> pattern.containsMatchIn(normalized) }
    }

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
        val lines = rows.replace(continuedEnergy, "$1 ")
            .replace(fatSubtype, "\n")
            .split(Regex("""\r?\n|(?<![а-яёa-z])(?=белк|жир|углевод|пищевые\s+волокна|protein|fat\b|carbohydrate|carbs\b)"""))
        fun findValue(field: LabelField, names: Regex, unit: Regex): Double? {
            val matching = lines.mapNotNull { line ->
                names.find(line)?.let { line.substring(it.range.last + 1) }
            }
            if (matching.size > 1) conflicts += field
            if (matching.size != 1) return null
            val values = unit.findAll(matching.single()).map {
                it.groupValues[1].replace(',', '.').toDoubleOrNull()
            }.toList()
            if (values.size != column.count) {
                if (values.isNotEmpty()) conflicts += field
                return null
            }
            return values[column.index]?.takeIf(Double::isFinite)
        }

        val gramUnit = if (allowRussianGramLookalike) "г|g|r" else "г|g"
        val grams = Regex("""(?<![\d.,-])(\d+(?:[.,]\d+)?)\s*(?:$gramUnit)(?![а-яa-z])""")
        val kcal = Regex("""(?<![\d.,-])(\d+(?:[.,]\d+)?)\s*(?:ккал|kcal)(?![а-яa-z])""")
        return ParsedLabel(
            basis = column.basis,
            calories = findValue(LabelField.CALORIES, Regex("""энерг|калори|energy|^\s*calories\b"""), kcal),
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
