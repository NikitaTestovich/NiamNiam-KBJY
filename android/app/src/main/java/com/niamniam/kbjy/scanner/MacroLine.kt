package com.niamniam.kbjy.scanner

// A single line of macros can survive when the basis on a curved package does not.
// Never insert the missing header into the primary OCR text.
private const val decimalAmount = """[ \t]*[-–—][ \t]*(\d{1,2}[.,]\d{1,2})[ \t]*"""
private const val decimalGram = decimalAmount + """г[ \t]*,[ \t]*"""
private const val macroAmounts =
    """(?<!\p{L})белки${decimalGram}жиры${decimalGram}углев(?:о|[ \t]+)ды${decimalGram}энергетическая[ \t]+ценность"""
private val macroLine = Regex(macroAmounts + """[ \t]*\(калорийность\)[;:]""")
private val paragraphLine = Regex(macroAmounts)
private const val productHeading = """значения\)\s*100\s*г\s*продукта\s*:?\s*"""
private val productBasis = Regex(productHeading + "$")
private val productWeight = Regex("""\d+\s*г\s*продукта""")
private val competingColumn = Regex("""порци|(?<!\d)(?!100\s*г)\d+(?:[.,]\d+)?\s*г\s*продукта|ломтик|на\s+100|100\s*(?:мл|ml)|(?<!\p{L})per\s+|serving|суточн""")
private val kjValue = Regex("""^[ \t]*(\d{1,4})[ \t]*кдж(?!\p{L})""")
private val wrappedKcal = Regex("""^[^\r\n]*(?:\r?\n[ \t]*){1,2}\((\d{1,3}(?:[.,]\d+)?)\s*ккал\)""")

internal fun hasMacroLine(text: String) = text.contains("калорийность", ignoreCase = true) &&
    macroLine.containsMatchIn(text.lowercase())

// A damaged word between two decimal amounts locates the row only. Both re-reads
// must explicitly name protein and fat, with gram units, on the same product line.
private val damagedPair = Regex(productHeading + "белки" + decimalAmount + """[а-яё]{1,4}""" +
    decimalAmount + """г[.,]?[ \t]*$""", RegexOption.MULTILINE)
private val namedPair = Regex("""ценность\s+\(?средние\s+""" + productHeading + "белки" +
    decimalAmount + """г[.,][ \t]*жиры""" + decimalAmount + """г[.,]?[ \t]*$""", RegexOption.MULTILINE)
private val followingKj = Regex("""^(?:\r?\n[ \t]*){1,2}[^\r\n]*?(?<![\d.,])(\d{1,4})[ \t]*кдж(?!\p{L})""")

internal fun hasDamagedPair(text: String) = text.contains("белки", ignoreCase = true) &&
    damagedPair.containsMatchIn(text.lowercase())

internal fun hasParagraphLine(text: String) = text.contains("углеводы", ignoreCase = true) &&
    paragraphLine.containsMatchIn(text.lowercase())

private data class MacroPair(val protein: Double, val fat: Double, val kj: Int)

private fun readPair(text: String, pattern: Regex): MacroPair? {
    val lower = text.lowercase()
    val match = pattern.findAll(lower).singleOrNull() ?: return null
    if (lower.split("белки").size != 2 || lower.split("кдж").size != 2 ||
        competingColumn.containsMatchIn(lower.substring(match.range.first)) ||
        productWeight.findAll(lower).count() != 1 ||
        LabelParser.hasBasisHeader(lower.substring(0, match.range.first))) return null
    val kj = followingKj.find(lower.substring(match.range.last + 1)) ?: return null
    val (protein, fat) = match.groupValues.drop(1).map { it.replace(',', '.').toDouble() }
    if (protein + fat > 100.0) return null
    return MacroPair(protein, fat, kj.groupValues[1].toInt())
}

internal fun recoverMacroPair(primary: String, read: (Int) -> String): ParsedLabel? {
    val pair = readPair(primary, damagedPair) ?: return null
    if (readPair(read(150), namedPair) != pair || readPair(read(152), namedPair) != pair) return null
    return ParsedLabel(LabelBasis.PER_100_GRAMS, null, pair.protein, pair.fat, null)
}

internal data class MacroRows(val first: TableLine, val second: TableLine)

// Overlapping OCR line boxes can include the surrounding ingredients. Use
// the words on consecutive baselines to bound two separate single-line reads.
internal fun macroRows(words: List<TableLine>, width: Int, height: Int): MacroRows? {
    val protein = words.singleOrNull { it.text.trim().equals("белки", true) } ?: return null
    val title = words.singleOrNull { it.text.trim().equals("энергетическая", true) } ?: return null
    val h = title.bottom - title.top
    if (h < 6 || title.top - protein.top !in h / 2..2 * h ||
        protein.bottom > title.top + h / 3 || protein.top < h / 6 || title.bottom + h / 3 > height) return null
    return MacroRows(
        TableLine("", 0, protein.top - h / 6, width, title.top + h / 6),
        TableLine("", 0, title.top - h / 3, width, title.bottom + h / 3),
    )
}

private val originalCarbs = Regex("""^[^\d\s]+""" + decimalAmount + """г[.,]\s*энергетическая(?!\p{L})""")
private val secondRow = Regex("""углеводы""" + decimalAmount +
    """г[.,]\s*энергетическая\s+ценность\s+\(калорийность\):\s*(\d{1,4})\s*кдж\s*\((\d{1,3})\s*ккал\)\.?""")

internal fun recoverMacroRows(primary: String, first: (Int) -> String, second: (Int) -> String): ParsedLabel? {
    val pair = readPair(primary, damagedPair) ?: return null
    val line = primary.lowercase().lineSequence().singleOrNull { it.contains("кдж") }?.trim() ?: return null
    if ("сахар" in line || "клетчат" in line || "волок" in line) return null
    val carbs = originalCarbs.find(line)?.groupValues?.get(1)?.replace(',', '.')?.toDouble() ?: return null
    if (pair.protein + pair.fat + carbs > 100) return null
    fun calories(width: Int): Double? {
        val top = first(width).trim().lowercase()
        if (!top.startsWith("пищевая ") || !namedPair.containsMatchIn(top)) return null
        val bottom = second(width).trim().lowercase()
        val match = secondRow.matchEntire(bottom) ?: return null
        if (readPair("$top\n$bottom", namedPair) != pair ||
            match.groupValues[1].replace(',', '.').toDouble() != carbs) return null
        return match.groupValues[3].toDouble()
    }
    val kcal = calories(120) ?: return null
    if (pair.kj / kcal !in 3.9..4.4 || printedEnergy.findAll(primary.lowercase()).any {
            it.groupValues[1].replace(',', '.').toDouble() != kcal
        } || calories(125) != kcal) return null
    return ParsedLabel(LabelBasis.PER_100_GRAMS, kcal, pair.protein, pair.fat, carbs)
}

private data class MacroLine(val grams: List<Double>, val kj: Int?, val kcal: Double?)

private val proteinHeading = Regex(productHeading + "белки" + decimalAmount + """(?![\d.,])""")
private val repeatedEnergy = Regex("""(?<![\p{L}\d.,])(\d{1,4})\s*кдж\s*\((\d{1,3})\s*кка[лп]\)""")
private val gramUnit = Regex("""^\s*г(?!\p{L})""")

// The unit immediately before the title must stay inside the crop. Leave a
// gap so the first letter of the title isn't read as a trailing digit.
internal fun wrappedCarbRegion(words: List<TableLine>, height: Int): TableLine? {
    val index = words.indices.singleOrNull { words[it].text.trim().equals("Энергетическая", true) } ?: return null
    val title = words[index]
    val unit = words.getOrNull(index - 1) ?: return null
    val h = title.bottom - title.top
    val pad = h / 6
    if (h < 6 || title.top < pad || title.bottom + pad > height ||
        !unit.text.trim().trimEnd('.', ',').equals("г", true) ||
        unit.top < title.top - pad || unit.bottom > title.bottom + pad ||
        title.left - unit.right !in h / 3..h) return null
    return TableLine("", 0, title.top - pad, title.left - h / 3, title.bottom + pad)
}

private val isolatedCarbs = Regex("""(?:г\s+)?[_–—-]?\s*углеводы""" + decimalAmount + """г[.,]?""")

internal fun ParsedLabel.withWrappedCarbs(read: (Int) -> String): ParsedLabel {
    if (basis != LabelBasis.PER_100_GRAMS || protein == null || fat == null || carbs != null) return this
    fun amount(width: Int) = isolatedCarbs.matchEntire(read(width).trim().lowercase())
        ?.groupValues?.get(1)?.replace(',', '.')?.toDouble()
    val grams = amount(160) ?: return this
    if (protein + fat + grams > 100 || amount(175) != grams) return this
    return copy(carbs = grams)
}

private val wrappedFat = Regex("""^[ \t]*г[.,][ \t]*жиры""" + decimalAmount + """г[.,]?[ \t]*[-–—]?[ \t]*$""")
private data class WrappedReading(
    val protein: Double, val kj: Int, val kcal: Double, val fat: Double?, val energyTitle: Boolean,
)

// Require the correctly spelled kcal unit on the initial pass. The two wider
// passes may confuse л with п, but must confirm both numbers and the protein unit.
internal fun recoverWrappedEnergy(primary: String, read: (Int) -> String): ParsedLabel? {
    fun extract(text: String, repeat: Boolean): WrappedReading? {
        val lower = text.lowercase()
        val heading = proteinHeading.find(lower) ?: return null
        if (productWeight.findAll(lower).count() != 1 || lower.split("белки").size != 2 ||
            lower.split("кдж").size != 2 || lower.split("кка").size != 2 ||
            competingColumn.containsMatchIn(lower) || LabelParser.hasBasisHeader(lower.take(heading.range.first))) return null
        val tail = lower.substring(heading.range.last + 1)
        if (repeat && !gramUnit.containsMatchIn(tail)) return null
        val lines = tail.lines()
        val fat = wrappedFat.matchEntire(lines.first())?.groupValues?.get(1)?.replace(',', '.')?.toDouble()
        val skipBlank = repeat && fat != null && lines.getOrNull(1)?.isBlank() == true
        val next = lines.getOrNull(if (skipBlank) 2 else 1) ?: return null
        val energy = (if (repeat) repeatedEnergy else printedEnergyPair).find(next) ?: return null
        val title = next.take(energy.range.first).contains("энергетическая ценность")
        if (!repeat && !title) return null
        val protein = heading.groupValues[1].replace(',', '.').toDouble()
        val kj = energy.groupValues[1].toInt()
        val kcal = energy.groupValues[2].replace(',', '.').toDouble()
        if (kj / kcal !in 3.9..4.4) return null
        return WrappedReading(protein, kj, kcal, fat, title)
    }
    val original = extract(primary, false) ?: return null
    fun confirm(width: Int) = extract(read(width), true)?.takeIf {
        it.protein == original.protein && it.kj == original.kj && it.kcal == original.kcal
    }
    val first = confirm(130) ?: return null
    val second = confirm(135) ?: return null
    val fat = first.fat?.takeIf {
        it == second.fat && it + original.protein <= 100 &&
            ("жиры" !in primary.lowercase() || original.fat == it)
    }
    // A missing repeated title is acceptable only with a matching named pair
    // and a second reading of the title directly before the same energy values.
    if (!first.energyTitle && !second.energyTitle) return null
    if (fat == null && (!first.energyTitle || !second.energyTitle)) return null
    return ParsedLabel(LabelBasis.PER_100_GRAMS, original.kcal, original.protein, fat, null)
}

private fun readMacroLine(text: String, requireHeading: Boolean, pattern: Regex = macroLine): MacroLine? {
    val lower = text.lowercase()
    if (competingColumn.containsMatchIn(lower) || LabelParser.hasBasisHeader(lower)) return null
    val match = pattern.findAll(lower).singleOrNull() ?: return null
    if (lower.split("белки").size != 2 || lower.split("кдж").size > 2 ||
        productWeight.findAll(lower).count() > 1) return null
    if (requireHeading && (!productBasis.containsMatchIn(lower.take(match.range.first)) ||
            "углеводы" !in match.value)) return null
    val grams = match.groupValues.drop(1).map { it.replace(',', '.').toDouble() }
    if (grams.sum() > 100.0) return null
    val tail = lower.substring(match.range.last + 1)
    val kj = kjValue.find(tail)?.groupValues?.get(1)?.toInt()
    val kcal = wrappedKcal.find(tail)?.groupValues?.get(1)?.replace(',', '.')?.toDouble()
    if (printedEnergy.findAll(lower).count() != (if (kcal == null) 0 else 1)) return null
    return MacroLine(grams, kj, kcal)
}

internal fun paragraphEnergyRegion(words: List<TableLine>, width: Int): TableLine? {
    val title = words.singleOrNull { it.text.trim().equals("энергетическая", true) } ?: return null
    val h = title.bottom - title.top
    // Keep the right margin (often a seam) out of the single-line OCR.
    if (h <= 0 || width - title.left !in 8 * h..32 * h) return null
    return title.copy(right = width - h)
}

// The kcal value wraps to the left of the next line. Keep the whole width
// for the heading and gram amounts, and leave the original crop if uncertain.
internal fun paragraphBand(words: List<TableLine>, title: TableLine, height: Int): TableLine? {
    val kcal = words.singleOrNull { it.text.trim().equals("ккал)", true) } ?: return null
    val h = title.bottom - title.top
    if (h < 5 || kcal.right > title.left || kcal.top - title.top !in h / 2..2 * h ||
        kcal.bottom <= title.bottom || kcal.bottom > height) return null
    val pad = h / 5
    return title.copy(top = maxOf(0, title.top - pad), bottom = minOf(height, kcal.bottom + pad))
}

private val energyStrip = Regex("""энергетическая\s+ценность\s+\(калорийность\)\s*[:;]\s*(\d{1,4})\s*кдж\s*[_|—]?""")
private val explicitKj = Regex("""(?<![\d.,])(\d{1,4})\s*кдж(?!\p{L})""")

private val curvedHeading = Regex("""(?<!\p{L})пищевая\s+ценность\s+в\s+100\s*г(?![\p{L}\d/])""")
private val curvedRow = Regex(
    """(?<![\p{L}\d.,-])(\d{1,2}[.,]\d{1,2})\s*г,\s*белка\s*[-—–=]\s*(\d{1,2}[.,]\d{1,2})\s*г,\s*""" +
        """углеводов\s*[-—–=]\s*(\d{1,2}[.,]\d{1,2})\s*г(?!\p{L})"""
)
private val fatTitle = Regex("""(?<!\p{L})жира\s*[-—–=]\s*$""")

private const val joinedAmount = """[ \t]*[-–—][ \t]*(\d{1,2}(?:[.,]\d{1,2})?)[ \t]*г(?!\p{L})"""
private val wrappedNutritionRows = Regex(
    """(?<!\p{L})п[ио]щевая\s+ценность\s+в\s*100\s*г\s*продукта[ \t]*\r?\n""" +
        """[ \t|]*\(средние значения\):[ \t]*белки$joinedAmount[;.,][ \t]*\r?\n""" +
        """[ \t|]*(?:[а-яa-z][ \t]+)?жиры$joinedAmount[;.,][ \t]*углеводы$joinedAmount""",
)
private val wrappedProductEnergy = Regex(
    """энергетическая\s+ценность[^\r\n]{0,28}\r?\n[ \t|]*в\s*100\s*г\s*продукта\s*[-—–:]\s*""" +
        """(\d{1,4})[ \t]*кд[ж»][ \t|]*\((\d{1,3})[ \t]*ккал\)""",
)

internal fun confirmWrappedNutrition(primary: String, read: () -> String): ParsedLabel? {
    fun amounts(text: String): Pair<List<Double>, Pair<Int, Int>>? {
        if (competingColumn.containsMatchIn(text) || text.split("ккал").size != 2) return null
        val rows = wrappedNutritionRows.findAll(text).singleOrNull() ?: return null
        val tail = text.substring(rows.range.last + 1)
        val energy = wrappedProductEnergy.find(tail) ?: return null
        if (!tail.take(energy.range.first).matches(Regex("""[\s|.,;]*(?:[а-яa-z]{1,2}[ \t]+)?"""))) return null
        val macros = rows.groupValues.drop(1).map { it.replace(',', '.').toDouble() }
        val pair = energy.groupValues.drop(1).map(String::toInt)
        if (pair[0].toDouble() / pair[1] !in 3.9..4.4 || macros.sum() > 100) return null
        return macros to (pair[0] to pair[1])
    }
    val original = primary.lowercase()
    if (LabelParser.singleBasis(original) != LabelBasis.PER_100_GRAMS) return null
    val (macros, energy) = amounts(original) ?: return null
    val repeated = read().lowercase()
    if (!printedEnergyPair.containsMatchIn(repeated) || amounts(repeated) != (macros to energy)) return null
    val (protein, fat, carbs) = macros
    return ParsedLabel(LabelBasis.PER_100_GRAMS, energy.second.toDouble(), protein, fat, carbs)
}

// The shaded edge can hide the unit. Both wider reads must recover the heading
// and name the same three amounts already visible in the original image.
internal fun recoverCurvedLabel(primary: String, read: (Int) -> String): ParsedLabel? {
    val raw = primary.lowercase()
    if (!raw.contains("пищевая") || LabelParser.hasBasisHeader(raw)) return null
    fun row(text: String): MatchResult? {
        if (competingColumn.containsMatchIn(text) || text.contains("насыщ") || text.contains("транс") ||
            text.split("ккал").size != 2 || text.split("жира").size > 2 ||
            text.split("белка").size != 2 || text.split("углеводов").size != 2) return null
        return curvedRow.find(text)
    }
    fun MatchResult.amounts() = groupValues.drop(1).map { it.replace(',', '.').toDouble() }
    val original = row(raw)?.amounts() ?: return null
    if (original.sum() > 100) return null
    fun confirmed(width: Int, repeat: Boolean): Pair<Int, Double>? {
        val text = read(width).lowercase()
        val heading = curvedHeading.findAll(text).singleOrNull() ?: return null
        if (LabelParser.singleBasis(text) != LabelBasis.PER_100_GRAMS) return null
        val match = row(text) ?: return null
        if (match.range.first <= heading.range.last || match.amounts() != original ||
            !fatTitle.containsMatchIn(text.take(match.range.first))) return null
        val tail = text.substring(match.range.last + 1)
        // A doubled letter is tolerated only on the confirmation pass, never in a number.
        val pair = printedEnergyPair.find(if (repeat) tail.replace("кддж/", "кдж/") else tail) ?: return null
        if (!repeat && !tail.take(pair.range.first).contains("энергетическая ценность")) return null
        val kj = pair.groupValues[1].toInt()
        val kcal = pair.groupValues[2].replace(',', '.').toDouble()
        return (kj to kcal).takeIf { kj / kcal in 3.9..4.4 }
    }
    val energy = confirmed(3160, repeat = false) ?: return null
    if (printedEnergy.findAll(raw.replace('/', ' ')).any { it.groupValues[1].replace(',', '.').toDouble() != energy.second } ||
        explicitKj.findAll(raw).any { it.groupValues[1].toInt() != energy.first } ||
        confirmed(3200, repeat = true) != energy) return null
    val (fat, protein, carbs) = original
    return ParsedLabel(LabelBasis.PER_100_GRAMS, energy.second, protein, fat, carbs)
}

// Keep the printed kcal only when both isolated kJ readings agree with it
// and with any fully legible kJ quantity in the paragraph.
internal fun recoverParagraphGrams(
    primary: String, readEnergy: (Int) -> String = { "" }, read: (Int) -> String,
): ParsedLabel? {
    if (!primary.contains("углеводы", ignoreCase = true)) return null
    val original = readMacroLine(primary, false, paragraphLine) ?: return null
    val kcal = original.kcal ?: return null
    val paragraphs = mutableListOf(primary)
    for (width in listOf(120, 140)) {
        val text = read(width)
        val confirmed = readMacroLine(text, true, paragraphLine) ?: return null
        if (confirmed.grams != original.grams || confirmed.kcal != original.kcal) return null
        paragraphs += text
    }
    val (protein, fat, carbs) = original.grams
    val grams = ParsedLabel(LabelBasis.PER_100_GRAMS, null, protein, fat, carbs)
    fun kilojoules(width: Int) = energyStrip.matchEntire(readEnergy(width).trim().lowercase())
        ?.groupValues?.get(1)?.toInt()
    val kj = kilojoules(100) ?: return grams
    if (kj / kcal !in 3.9..4.4 || paragraphs.any {
            it.contains("кдж", true) && explicitKj.find(it.lowercase())?.groupValues?.get(1)?.toInt() != kj
        } || kilojoules(120) != kj) return grams
    return grams.copy(calories = kcal)
}

internal fun recoverMacroLine(primary: String, read: (Int) -> String): ParsedLabel? {
    val original = readMacroLine(primary, requireHeading = false) ?: return null
    val kj = original.kj ?: return null
    val first = readMacroLine(read(140), requireHeading = true) ?: return null
    if (first.grams != original.grams || first.kj != kj) return null
    val second = readMacroLine(read(145), requireHeading = true) ?: return null
    if (second.grams != original.grams) return null
    val calories = first.kcal?.takeIf {
        it == second.kcal && (original.kcal == null || original.kcal == it) &&
            second.kj == kj && kj / it in 3.9..4.4
    }
    val (protein, fat, carbs) = original.grams
    return ParsedLabel(LabelBasis.PER_100_GRAMS, calories, protein, fat, carbs)
}
