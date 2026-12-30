package com.niamniam.kbjy.scanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertArrayEquals
import org.junit.Test

class ProductPanelTest {
    private val grams = ParsedLabel(LabelBasis.PER_100_GRAMS, null, null, null, null)
    private val ml = grams.copy(basis = LabelBasis.PER_100_MILLILITERS)

    @Test fun oversizedEnergyNeedsTheSamePrintedDecimalsOnBothRetries() {
        val primary = "Пищевая ценность 100г продукта: белки — 0,5 г\n" +
            "Ценность (калорийность) — 3074 6 КДж (7477 ккал)"
        val raw = grams.copy(calories = 7477.0, protein = 0.5)
        val pair = "3074,6 кДж (747,7 ккал)"
        fun scan(text: String = primary, second: String = pair, label: ParsedLabel = raw) =
            recoverDecimalEnergy(text, label) { if (it == 140) pair.replace(',', '.') else second }
        assertEquals(raw.copy(calories = 747.7), scan(second = "$pair."))
        for (bad in listOf("3074,6 кДж (7477 ккал)", "3074,6 кДж (747 7 ккал)", "3074,6 кДж (747,1 ккал)",
            "5074,6 кДж (747,7 ккал)", "$pair 80 ккал", "", "747,7 ккал")) assertNull(bad, scan(second = bad))
        for (bad in listOf("$primary на порцию", "$primary 100 мл", "$primary 90 ккал",
            primary.replace("3074", "3071"), primary.replace("7477", "7479"),
            primary.replace("100г", "100мл"))) assertNull(bad, scan(bad))
        assertNull(scan(label = raw.copy(conflicts = setOf(LabelField.PROTEIN))))
        assertNull(scan(label = raw.copy(calories = 747.7)))
        assertNull(scan(label = raw.copy(basis = LabelBasis.PER_SERVING)))
    }

    @Test fun sucroseCannotSubstituteForTotalCarbsOnPatternedRows() {
        val heading = "Пищевая ценность 100 г продукта:"
        val table = "$heading\nБелок 8,0 г\nУглеводы 56,0 г\nв т.ч. сахарозы 43,5 г\n" +
            "Энергетическая ценность\n(калорийность) 330 ккал / 1380 кДж"
        val damaged = table.replace("Углеводы", "упаведы")
        val expected = grams.copy(calories = 330.0, protein = 8.0, carbs = 56.0)
        fun scan(original: String, second: String = damaged, title: String = table) =
            recoverSugarRows(original) { when (it) {
                1300 -> damaged
                1000 -> second
                else -> title
            } }
        assertEquals(expected, scan(table.replace("100 г", "100°").replace("56,0 г", "Е 56,0 5")))
        assertEquals(expected, scan("Массовая доля жира 8,5 %\n$damaged"))
        assertEquals(expected, scan(table, second = damaged.replace("Белок ", "Белок | ")))
        assertNull(scan(table.replace("8,0 г", "8,6 г")))
        assertNull(scan(table.replace("43,5 г", "45,5 г")))
        assertNull(scan(damaged, title = table.replace("330", "830")))
        assertNull(scan(damaged, title = damaged))
        assertNull(scan(damaged, title = table.replace("56,0", "43,5")))
        for (invalid in listOf(damaged.replace("100 г", "100 мл"), damaged.replace("56,0", "43,5"),
            damaged.replace("43,5", "43,6"), damaged.replace("330", "830"), damaged.replace("8,0 г", "80 г"),
            damaged.replace("56,0 г", "56:0 г"), damaged.replace("сахарозы", "углеводы"),
            "$damaged\nна порцию", "$damaged\nУглеводы 12 г", "$damaged\n$heading")) {
            assertNull(invalid, scan(table, second = invalid))
        }
        assertNull(scan(table.replace("56,0", "56,2")))
        for (raw in listOf("", "$table на порцию", table.replace("100 г", "100 мл"), "$table\n100 мл")) {
            assertNull(recoverSugarRows(raw) { error("Unnecessary OCR") })
        }
    }

    @Test fun decimalEnergyCropNeedsBothUnitsInOneRow() {
        fun word(text: String, x: Int) = TableLine(text, x, 20, x + 36, 68)
        val words = listOf("3074", "6", "кДж", "(7477", "ккал)").mapIndexed { i, part -> word(part, i * 40) }
        assertEquals(TableLine("", 0, 12, 200, 74), decimalEnergyRegion(words, 200, 75))
        assertNull(decimalEnergyRegion(words.drop(1), 200, 75))
        assertNull(decimalEnergyRegion(words.dropLast(1), 200, 75))
        assertNull(decimalEnergyRegion(words.dropLast(1) + word("ккал)", 160).copy(top = 70), 200, 75))
    }

    @Test fun shadedRowsRequireOneReadableGramHeading() {
        val header = "Пищевая ценность 100 г продукта\n(средние значения):"
        assertTrue(hasPalePanelHeading(header))
        for (invalid in listOf("100 г продукта", header.replace("100 г", "100 мл"), "$header на порцию",
            "$header\n$header", "$header\nper serving", "$header\n20 ккал", "$header\n100 мл")) {
            assertFalse(invalid, hasPalePanelHeading(invalid))
        }
    }

    @Test fun energyAndEachLightRowNeedMatchingNumbersWithPrintedUnits() {
        val energy = "186,4 кДж (44,3 ккал)"
        val expected = grams.copy(calories = 44.3, fat = 1.5, carbs = 4.7)
        fun read(second: String = energy, fat: String = "1.5 г", title: String = "Углеводы") =
            confirmPalePanel(energy, second, { if (it == 1) "Жиры '" else title }) { line, scale ->
                if (line == 2) "4,7 г" else if (scale == 11) "1,5 г" else fat
            }
        assertEquals(expected, read(energy.replace(',', '.')))
        for (bad in listOf("15 г", "1.5", "1.5 мг", "1.5 г 0.9 г", "1,6 г")) {
            assertEquals(expected.copy(fat = null), read(fat = bad))
        }
        for (bad in listOf("сахар", "Углеводы из них сахара", "Угле", "Жиры", "")) {
            assertEquals(expected.copy(carbs = null), read(title = bad))
        }
        for (bad in listOf("", "44,3 ккал", "186,4 кДж (443 ккал)", "186,5 кДж (44,3 ккал)", "$energy $energy")) {
            assertNull(read(bad))
        }
        val inconsistent = "100 кДж (50 ккал)"
        assertNull(confirmPalePanel(inconsistent, inconsistent, { error("name") }, { _, _ -> error("amount") }))
    }

    @Test fun splitProteinRequiresMatchingTenthsAndGramsWithoutChangingTheOtherRows() {
        val energy = "186,4 кДж (44,3 ккал)"
        val partial = grams.copy(calories = 44.3, fat = 1.5, carbs = 4.7)
        fun read(first: String, second: String = first, title: String = "Белки") =
            confirmPalePanel(energy, energy, { listOf(title, "Жиры", "Углеводы")[it] }) { line, scale ->
                when (line) {
                    0 -> if (scale == 9) first else second
                    1 -> "1,5 г"
                    else -> "4,7 г"
                }
            }
        assertEquals(partial.copy(protein = 3.0), read("3,0 г", "3.0 г"))
        assertEquals(partial.copy(protein = 11.2), read("11,2 г"))
        assertEquals(partial, read("3,0 г", "3,1 г"))
        assertEquals(partial, read("3,0 г", "3,0 мг"))
        assertEquals(partial, read("3,0 г", title = "Сахар"))
        for (bad in listOf("3,09", "3,09 г", "30 г", "3,0", "3,0 %", "94,0 г", "")) {
            assertEquals(bad, partial, read(bad))
        }
    }

    @Test fun panelTracksTheCurvedEdgeAndRefusesAnIncompleteEnergyRow() {
        val w = 240
        val h = 160
        val edge = IntArray(w) { 115 - (it - w / 2) * (it - w / 2) / 800 }
        val pixels = IntArray(w * h) { i -> if (i / w in (edge[i % w] - 75) until edge[i % w]) 0x98b5c3 else 0xffffff }
        val original = pixels.copyOf()
        val panel = checkNotNull(palePanel(w, h, pixels))
        assertEquals(25, panel.rowHeight)
        assertTrue(edge.indices.all { kotlin.math.abs(edge[it] - panel.bottom[it]) <= 2 })
        assertArrayEquals(original, pixels)
        assertNull(palePanel(w, 130, pixels.copyOf(w * 130)))
        assertNull(palePanel(w, h, IntArray(w * h) { 0x98b5c3 }))
        assertNull(palePanel(w, h, IntArray(w * h) { 0xffffff }))
        for (column in listOf(w / 2, w * 85 / 100)) {
            val extra = pixels.copyOf()
            extra[(edge[column] - 62) * w + column] = 0xffffff
            assertFalse(checkNotNull(palePanel(w, h, extra)).clearProtein)
            extra[(edge[column] - 12) * w + column] = 0xffffff
            assertNull(palePanel(w, h, extra))
        }
    }
    private val dry = "Средние значения) в 100 гсухого продукта: белки — ?\n" +
        "жиры — 18,0 г, углеводы — 48,0 г. Энергетическая ценность 1590 кДж (380 ккал)"
    private val liquid = "ценность 100 мл продукта\nВитамин B2, мг\nКальций, мг"
    private val energyRow = "кДж (ккал) | 250 (60)"
    private val amounts = "(средние значения): белки — 9,5 г, жиры — 16 г,"
    private val pair = "960 кДж /230 ккал"
    private val damaged = "100 ??? $amounts\nкалорийность: $pair"
    private val wrapped = "Пищевая ценность в 100 гп\n\nродукта $amounts\nуглеводы — 11 г;\n$pair"

    @Test fun requiresTheSameProductAndComparesEachNutrientSeparately() {
        fun scan(again: String) = recoverProductPanel(dry, dry) {
            assertEquals(PanelPass.BLOCK, it)
            again
        }
        val result = grams.copy(calories = 380.0, fat = 18.0, carbs = 48.0)
        assertEquals(result, scan(dry.replace("гсухого", "г сухого").replace("18,0", "18.0")))
        assertEquals(result.copy(fat = null), scan(dry.replace("18,0", "1,8")))
        assertEquals(grams, scan(dry.replace("380", "360")))
        assertEquals(grams, scan(dry.replace("1590", "1500")))
        assertEquals(grams, scan(dry.replace("кДж", "Дж")))
        for (retry in listOf("", dry.replace("гсухого", "мл сухого"), dry.replace("сухого ", ""),
            dry + "\nper serving", dry + "\n" + dry)) assertNull(retry, scan(retry))
        val heading = "Значения пищевой ценности 100 г продукта: белки 5 г, жиры 2 г"
        assertEquals(grams, recoverProductPanel(heading, heading) { heading })
        val impossible = dry.replace("18,0", "81,0")
        assertEquals(grams.copy(calories = 380.0), recoverProductPanel(impossible, impossible) { impossible })
    }

    @Test fun truncatedTitleNeedsNutritionContextAndAnUnambiguousEnergyRowTwice() {
        fun scan(large: String, small: String = energyRow) = recoverProductPanel(liquid, liquid) {
            when (it) {
                PanelPass.SPARSE -> large
                PanelPass.SMALL -> small
                else -> error("Unexpected $it")
            }
        }
        val table = "$liquid\n$energyRow"
        assertEquals(ml.copy(calories = 60.0), scan(table))
        assertNull(scan(table.replace("мл", "г")))
        assertNull(scan(table + "\nна порцию"))
        for (other in listOf("250 (60)", "кДж (ккал) 250 (60) 78 (19)", "$energyRow\n$energyRow",
            "$energyRow\nна порцию", "кДж (ккал) 260 (62)", "кДж (ккал) 250 (6)")) {
            assertEquals(other, ml, scan(table, other))
        }
        assertEquals(ml, scan(liquid))
        assertEquals(ml, scan(table, "$energyRow\n100 г"))
        assertNull(scan("$table\n100 мл продукта\nценность 100 мл продукта"))
    }

    @Test fun wrappedWordRequiresTwoIdenticalHeadersAndPlausibleCompleteNumbers() {
        fun scan(first: String, second: String) = recoverProductPanel(damaged, damaged) {
            when (it) {
                PanelPass.SPARSE -> first
                PanelPass.WIDE -> second
                else -> error("Unexpected $it")
            }
        }
        assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, 230.0, 9.5, 16.0, 11.0),
            scan(wrapped, wrapped.replace("гп\n\nродукта", "г продукта")))
        assertNull(scan("масса 100 г", wrapped))
        assertNull(scan(wrapped, "нет заголовка"))
        assertNull(scan(wrapped, wrapped.replace("гп", "мл п")))
        assertNull(scan(wrapped, "$wrapped\nна порцию"))
        assertNull(scan(wrapped + "\nна порцию", wrapped))
        assertEquals(grams, scan(wrapped, wrapped.replace("230", "231")))
        assertEquals(grams, scan(wrapped.replace("230", "231"), wrapped))
        assertEquals(grams.copy(calories = 230.0), recoverProductPanel(
            damaged.replace("калорийность", "углеводы — 1,1 г; калорийность"), damaged) { wrapped })
        for (change in listOf("9,5" to "9,6", "16" to "15", "11" to "1", "11" to "?")) {
            val other = wrapped.replace(change.first, change.second)
            assertEquals(grams.copy(calories = 230.0), scan(other, other))
        }
    }

    @Test fun neverGuessesFromNetWeightCompetingColumnsOrDamagedDigits() {
        for (bad in listOf("Масса нетто 100 г продукта: белки 10 г", "Ценность 100 мл продукта",
            dry.replace("100", "109"), "Пищевая ценность 109 г продукта: $amounts $pair",
            "$dry\nна 100 мл", "$liquid\nна порцию", "$liquid\nper serving", "$dry\n100 мл",
            damaged.replace("960", "160"), damaged.replace("кДж", "ккал"))) {
            assertNull(bad, recoverProductPanel(bad, bad) { error("Unnecessary OCR on $bad") })
        }
        assertNull(recoverProductPanel(dry, "на порцию 30 г") { error("Ambiguous") })
        assertNull(recoverProductPanel(dry, "100 мл продукта") { error("Different units") })
        assertNull(recoverProductPanel(dry, "на 100 г") { error("Existing basis") })
    }

    @Test fun lineBreakInsideOneEnergyTitleMustNotHideAgreedMacros() {
        val split = "$amounts\nэнергетическая\nусловия хранения: ценность/калорийность: $pair"
        val label = ParsedLabel(LabelBasis.PER_100_GRAMS, 230.0, 9.5, 16.0, 11.0)
        assertEquals(label, recoverProductPanel(split, split) { wrapped })
        val duplicateMacro = "$split\nуглеводы 7 г\nуглеводы 11 г"
        assertEquals(grams.copy(calories = 230.0), recoverProductPanel(duplicateMacro, duplicateMacro) { wrapped })
        val duplicateKcal = "$split\nЭнергия 215 ккал"
        assertNull(recoverProductPanel(duplicateKcal, duplicateKcal) { error("Multiple kcal values") })
    }
}
