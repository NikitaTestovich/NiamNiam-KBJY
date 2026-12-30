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
    val alternatives: Map<LabelField, List<Double>> = emptyMap(),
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
                "|(" + start + nutrition + """)\s*:?\s*100\s*гхлопьев\s*:\s*(?=белки|жиры|углеводы)""" +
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
    private val columnDivider = Regex("""[\p{Zs}\t|:/_—–-]+$""")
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
    private val sugarHeading = Regex("""сахар|sugar""")
    // OCR can join a printed unit to the next heading, putting both values on one row.
    private val joinedGramUnit = Regex(
        """(\d[ \t]*(?:м?г|m?g))(?=белк|жир|углевод|protein|fat\b|carbohydrate|carbs\b)"""
    )
    // Keep subtype amounts out of the total even when OCR lost the total's heading.
    private val fatSubtype = Regex(
        """\b(?:(?:mono|poly)?unsaturated|saturated|trans)\s*fat\b""" +
            """|(?<!\p{L})(?:(?:моно|поли)?не)?насыщенн[а-яё]*(?:\s+жир[а-яё]*)?""" +
            """|(?<!\p{L})транс[\s-]*жир[а-яё]*|(?<!\p{L})жирн[а-яё]*\s+кислот[а-яё]*"""
    )

    internal fun hasBasisHeader(text: String): Boolean {
        val normalized = text.lowercase(Locale.ROOT)
        return basisPatterns.any { (_, pattern) -> pattern.containsMatchIn(normalized) }
    }

    internal fun singleBasis(text: String): LabelBasis? =
        findColumn(text.lowercase(Locale.ROOT))?.takeIf { it.count == 1 }?.basis

    fun parse(text: String): ParsedLabel = parse(text, allowRussianGramLookalike = false)

    internal fun confirmedServingRows(text: String, english: String): ParsedLabel? {
        val column = findColumn(english.lowercase(Locale.ROOT)) ?: return null
        val factor = column.factor ?: return null
        val original = text.lowercase(Locale.ROOT)
        if (!matchingServingHeader(original, column.index, factor)) return null
        return parseRows(original, column, false)
    }

    internal fun parse(text: String, allowRussianGramLookalike: Boolean): ParsedLabel {
        val normalized = text.lowercase(Locale.ROOT)
        val column = findColumn(normalized) ?: return ParsedLabel(null, null, null, null, null,
            if (hasBasisHeader(normalized)) setOf(LabelField.BASIS) else emptySet())
        return parseRows(normalized, column, allowRussianGramLookalike)
    }

    // The caller has already checked the printed header in two readings of this panel.
    internal fun parseConfirmedRows(rows: String, basis: LabelBasis): ParsedLabel =
        parseRows(rows.lowercase(Locale.ROOT), Column(basis, 0, 1), false)

    private fun parseRows(normalized: String, column: Column, allowRussianGramLookalike: Boolean): ParsedLabel {
        val conflicts = mutableSetOf<LabelField>()

        // A single printed line may contain several nutrients. Restrict each number to its own field.
        val rows = if (column.basis == LabelBasis.PER_SERVING && "nutrition facts" in normalized) {
            normalized.replace(usCalories, "calories $1 kcal")
        } else normalized
        val aligned = when {
            column.count == 1 -> expandRowUnits(alignMacroRows(rows), column.basis)
            column.factor != null -> expandServingUnits(rows)
            else -> rows
        }
        val lines = aligned.replace(wrappedEnergyTitle, "энергетическая ценность")
            .replace(splitEnergyPair, "$1 ")
            .replace(continuedEnergy, "$1 ")
            .replace(fatSubtype, "\n")
            .replace(joinedGramUnit, "$1\n")
            .split(Regex("""\r?\n|(?<![а-яёa-z])(?=белк|жир|углевод|пищевые\s+волокна|protein|fat\b|carbohydrate|carbs\b)"""))
        fun findValue(field: LabelField, names: Regex, unit: Regex): Double? {
            val matching = lines.mapNotNull { line ->
                names.find(line)?.let { line.substring(it.range.last + 1) }
            }
            if (matching.size > 1) conflicts += field
            if (matching.size != 1) return null
            val raw = matching.single()
            // OCR can join a total and its sugar breakdown on the same line.
            val row = if (field == LabelField.CARBS) raw.take(sugarHeading.find(raw)?.range?.first ?: raw.length) else raw
            val matches = unit.findAll(row).toList()
            // A missing per-100 heading can leave only "per serving" above two columns.
            // A lone value on another row may belong to either column.
            if (column.basis == LabelBasis.PER_SERVING && matches.size > 1) conflicts += LabelField.BASIS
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
            if (!servingAgrees(values, column.index, column.factor, field) ||
                (column.count == 2 && field == LabelField.CALORIES && !energyColumnsAgree(row, values))) {
                conflicts += field
                return null
            }
            return values[column.index]?.takeIf(Double::isFinite)
        }

        val gramUnit = if (allowRussianGramLookalike) "г|g|r" else "г|g"
        val grams = Regex("""(?<![\p{L}\d.,-])(\d+(?:[.,]\d+)?)\s*(?:$gramUnit)(?![а-яa-z])""")
        val kcal = Regex("""(?<![\p{L}\d.,-])(\d+(?:[.,]\d+)?)\s*(?:ккал|kcal)(?![а-яa-z])""")
        val parsed = ParsedLabel(
            basis = column.basis,
            calories = findValue(LabelField.CALORIES, energyTitle, kcal),
            protein = findValue(LabelField.PROTEIN, Regex("""белк|protein"""), grams),
            fat = findValue(LabelField.FAT, Regex("""жир|(?<![a-z])fat(?![a-z])"""), grams),
            carbs = findValue(LabelField.CARBS, Regex("""углевод|carbohydrate|carbs"""), grams),
            conflicts = conflicts.toSet(),
        )
        return if (LabelField.BASIS in conflicts) ParsedLabel(null, null, null, null, null, parsed.conflicts)
        else parsed
    }

    private data class Column(val basis: LabelBasis, val index: Int, val count: Int, val factor: Double? = null)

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
            .replace(dividerNoise, "$1").replace(columnDivider, "")
        val per100 = bases.single { it != LabelBasis.PER_SERVING }
        val size = if (bases.first() == LabelBasis.PER_SERVING) gap else {
            if (gap.isNotEmpty()) return null
            text.substring(headers.last().second.last + 1).lineSequence().first().replace(columnDivider, "")
        }
        // An unreadable or incompatible size must not disable validation of explicit-unit rows.
        val factor = if (size.isEmpty()) null else servingFactor(size, per100) ?: return null
        return Column(per100, index = bases.indexOf(per100), count = 2, factor = factor)
    }
}
