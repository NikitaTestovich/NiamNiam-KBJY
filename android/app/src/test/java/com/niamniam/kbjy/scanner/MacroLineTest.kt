package com.niamniam.kbjy.scanner

import org.junit.Assert.*
import org.junit.Test

class MacroLineTest {
    @Test fun confirmsJoinedDashesAndWrappedEnergyOnAnotherReading() {
        val raw = """
            Пищевая ценность в 100 г продукта
            | (средние значения): белки -7,2 г;
            e жиры-1,9 г; углеводы -52 г |
            hy Энергетическая ценность рее р
            в 100 гпродукта - 1080 кд» | (250 ккал).
        """.trimIndent()
        val retry = """
            Пощевая ценность в 100 Г продукта
            (средние значения): белки -7.2 г;
            жиры-1,9 г; углеводы -52 г.
            Энергетическая ценность (калорийность) _
            в100 гпродукта - 1080 кДЖ(250 ккал). |
        """.trimIndent()
        assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, 250.0, 7.2, 1.9, 52.0),
            confirmWrappedNutrition(raw) { retry })
        for (bad in listOf(retry.replace("7.2", "72"), retry.replace("1080", "1090"),
            retry.replace("250", "251"), retry.replace("кДЖ", "кд»"), "$retry\nНа порцию",
            retry.replace("углеводы", "сахар"), retry.replace("жиры-", "жиры --"),
            retry.replace("жиры-1,9 г", "жиры-1,9 мг"), "$retry\n$retry")) {
            assertNull(bad, confirmWrappedNutrition(raw) { bad })
        }
        assertNull(confirmWrappedNutrition(raw.replace("белки", "сахар")) { error("No retry without the full row") })
        assertNull(confirmWrappedNutrition(raw.replace("1080", "1800")) { retry.replace("1080", "1800") })
    }

    @Test fun usesOnlyAdjacentUnambiguousRowAnchorsWithinTheImage() {
        val protein = TableLine("Белки", 350, 50, 410, 76)
        val energy = TableLine("Энергетическая", 100, 80, 260, 110)
        val words = listOf(protein, energy)
        assertEquals(MacroRows(TableLine("", 0, 45, 600, 85), TableLine("", 0, 70, 600, 120)),
            macroRows(words, 600, 200))
        assertNull(macroRows(words, 600, 119))
        assertNull(macroRows(words + energy, 600, 200))
        assertNull(macroRows(listOf(protein.copy(top = 8, bottom = 34), energy), 600, 200))
        assertNull(macroRows(listOf(protein.copy(top = 95, bottom = 122), energy), 600, 200))
    }

    @Test fun confirmsBothFullPhotoRowsWithMatchingUnitsAmountsAndPrintedEnergy() {
        val raw = "значения) 100 гпродукта: белки - 4,5 мы -3.2 Г,\n“abc - 16,2 г. Энергетическая ть 468 кДж се ккал)."
        val top = "Пищевая ценность (средние значения) 100 гпродукта: белки - 4,5 г, жиры - 3,2 г,"
        val bottom = "углеводы - 16,2 г. Энергетическая ценность (калорийность): 468 кДж (112 ккал)."
        assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, 112.0, 4.5, 3.2, 16.2),
            recoverMacroRows(raw, { top }, { if (it == 120) bottom else bottom.replace("16,2", "16.2") }))
        for (bad in listOf(bottom.replace("112", "113"), bottom.replace("468", "469"),
            bottom.replace("16,2", "16,3"), bottom.replace("г.", "мг."), bottom.replace("углеводы", "сахар"),
            bottom + " на порцию", bottom.replace("ккал", "кДж"))) {
            assertNull(bad, recoverMacroRows(raw, { top }, { if (it == 125) bad else bottom }))
        }
        for (bad in listOf(top.replace("4,5", "4,6"), top.replace("жиры", "сахар"),
            top.replace("100 г", "100 мл"), top.replace("3,2", "3,3"))) {
            assertNull(bad, recoverMacroRows(raw, { if (it == 125) bad else top }, { bottom }))
        }
        for (bad in listOf(raw.replace("се ккал", "110 ккал"), raw.replace("16,2", "15,2"),
            raw.replace("“abc", "сахар"), raw.replace("16,2", "96,2"), raw + "\nна порцию")) {
            assertNull(bad, recoverMacroRows(bad, { top }, { bottom }))
        }
        assertNull(recoverMacroRows(raw, { top }, { bottom.replace("112", "130") }))
    }

    @Test fun paragraphRetryKeepsBothLinesOnlyForOneWrappedKcalUnit() {
        val title = TableLine("Энергетическая", 400, 50, 960, 90)
        val kcal = TableLine("кКал)", 60, 88, 125, 120)
        fun band(vararg words: TableLine) = paragraphBand(words.toList(), title, 200)
        assertEquals(title.copy(top = 42, bottom = 128), band(title, kcal))
        assertEquals(title.copy(top = 42, bottom = 120), paragraphBand(listOf(kcal), title, 120))
        assertNull(band())
        assertNull(band(kcal, kcal))
        assertNull(band(kcal.copy(text = "кДж)")))
        assertNull(band(kcal.copy(right = 500)))
        assertNull(band(kcal.copy(top = 50)))
        assertNull(band(kcal.copy(top = 140, bottom = 165)))
        assertNull(band(kcal.copy(bottom = 220)))
    }

    @Test fun isolatesOneEnergyHeadingAndExcludesThePackageEdge() {
        val title = TableLine("Энергетическая", 400, 50, 700, 90)
        assertEquals(title.copy(right = 960), paragraphEnergyRegion(listOf(title), 1000))
        assertNull(paragraphEnergyRegion(listOf(title, title), 1000))
        assertNull(paragraphEnergyRegion(listOf(title), 710))
        assertNull(paragraphEnergyRegion(listOf(title), 2000))
    }

    @Test fun croppedCaloriesNeedTwoConsistentKjReadingsAndThreePrintedKcal() {
        val row = retry.replace("115 кДж", "15")
        val strip = "Энергетическая ценность (калорийность): 115 кДж"
        val grams = expected.copy(calories = null)
        val widths = mutableListOf<Int>()
        assertEquals(expected, recoverParagraphGrams(row, { widths += it; "$strip _" }) { retry })
        assertEquals(listOf(100, 120), widths)
        for (bad in listOf("", strip.replace("115", "116"), strip.replace("кДж", "ккал"),
            "$strip 3", "$strip на порцию", strip.replace("калорийность", "сахар"))) {
            assertEquals(grams, recoverParagraphGrams(row, { if (it == 100) strip else bad }) { row })
        }
        assertEquals(grams, recoverParagraphGrams(row, { strip.replace("115", "215") }) { row })
        assertEquals(grams, recoverParagraphGrams(row, { strip }) { retry.replace("115", "114") })
        assertNull(recoverParagraphGrams(row, { error("unexpected read") }) { row.replace("28", "29") })
    }

    private val damaged = "значения) 100 гпродукта: белки - 5,5 мы -4.3 Г,\n- 28,9 г. Энергетическая 744 кДж"
    private val pair = "ценность средние значения) 100 гпродукта: белки -5.5 г. жиры -4,3 г.\n\n28.9 г. 744 кДж (176 ккап)"

    @Test fun requiresBothNamesAndUnitsOnEachReread() {
        assertTrue(hasDamagedPair(damaged))
        assertFalse(hasDamagedPair(pair))
        assertFalse(hasDamagedPair("жиры -4,3 г"))
        val result = recoverMacroPair("Разогрейте порцию 2-3 минуты\n$damaged") {
            if (it == 150) pair else pair.replace("5.5", "5,5")
        }
        assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, null, 5.5, 4.3, null), result)
        for (bad in listOf(pair.replace("жиры", "норы"), pair.replace("5.5 г", "5.5 мг"),
            pair.replace("5.5", "5.8"), pair.replace("4,3", "43"), pair.replace("744", "774"),
            pair.replace("100 г", "100 мл"), pair.replace("100 г", "10 г"),
            pair.replace("жиры", "насыщенные жиры"), pair + "\nper serving")) {
            assertNull(bad, recoverMacroPair(damaged) { if (it == 150) pair else bad })
            assertNull(bad, recoverMacroPair(damaged) { bad })
        }
    }

    @Test fun rejectsOtherColumnsAndUnrelatedEnergyBeforeRereading() {
        for (bad in listOf(damaged.replace("5,5", "55"), damaged.replace("5,5", "99,5"),
            damaged.replace("\n", "\nпосторонний текст\n"), damaged.replace("кДж", "ккал"),
            damaged + "\nбелки 2 г", damaged + "\nна порцию", "per 100 ml\n$damaged",
            "50 г продукта\n$damaged", damaged + "\nper 50 g", damaged + "\nper serving",
            damaged + "\n880 кДж", damaged + "\n$damaged")) {
            assertNull(bad, recoverMacroPair(bad) { error("Unnecessary OCR") })
        }
    }

    @Test fun suffixOfAnotherWordDoesNotStartAnEnglishColumn() {
        val label = recoverMacroPair("$damaged\nАдрес Tepper\n") { "$pair\nblack pepper extract" }
        assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, null, 5.5, 4.3, null), label)
    }

    @Test fun croppedParagraphRequiresThreeMatchingRowsAndTwoExplicitGramHeadings() {
        val primary = "значения) 100 т продукта " + retry.removePrefix(heading).replace("(калорийность): 115 кДж", "(калорийновь}:")
        val reread = retry.replace("115 кДж", "15")
        assertTrue(hasParagraphLine(primary))
        assertFalse(hasParagraphLine("углеводы 7 г"))
        assertFalse(hasParagraphLine("белки 3 г"))
        assertEquals(expected.copy(calories = null), recoverParagraphGrams(primary) { reread })
        assertNull(recoverParagraphGrams("жиры 3 г") { error("Unnecessary OCR") })
        assertNull(recoverParagraphGrams("углеводы 7 г") { error("Unnecessary OCR") })
        assertNull(recoverParagraphGrams(primary.substringBefore('\n')) { error("Unnecessary OCR") })
        for (bad in listOf(reread.replace("1,8", "1,3"), reread.replace("28", "23"),
            reread.replace("100 г", "100 мл"), reread.replace("2,2 г", "2,2 мг"),
            reread + "\nна порцию", "100 г продукта\n$reread", reread.replace("углеводы", "сахар"))) {
            assertNull(bad, recoverParagraphGrams(primary) { if (it == 120) reread else bad })
        }
    }

    private val raw = "белки -0,2 г, жиры - 2,2 г, углев ды - 1,8 Г, энергетическая ценность (калорийность); 115 кДж |"
    private val heading = "значения) 100 г продукта "
    private val retry = heading + raw.replace("углев ды", "углеводы").replace("; 115 кДж |", ": 115 кДж") +
        "\n(28 ккал) Упаковано под вакуумом"
    private val expected = ParsedLabel(LabelBasis.PER_100_GRAMS, 28.0, 0.2, 2.2, 1.8)

    @Test fun requiresTwoHeadingsAndThreeMatchingDecimalRows() {
        assertTrue(hasMacroLine(raw))
        assertFalse(hasMacroLine("белки 10 г"))
        assertFalse(hasMacroLine("калорийность 28 ккал"))
        val widths = mutableListOf<Int>()
        val actual = recoverMacroLine(raw) {
            widths += it
            if (it == 140) retry.replace("\n(", "\n\n(") else retry.replace("0,2", "0.2")
        }
        assertEquals(listOf(140, 145), widths)
        assertEquals(expected, actual)
        assertEquals(expected, recoverMacroLine(raw + "\n(28 ккал)") { retry })
    }

    @Test fun noRetryForAmbiguousOrDamagedPrimaryTable() {
        for (invalid in listOf(raw.replace("115 кДж", "115"), raw.replace("0,2", "02"),
            raw.replace("2,2", "99,2"), raw.replace("0,2", "<0,2"), raw + "\n115 кДж",
            raw + "\nбелки - 5 г", raw + "\n$raw", raw + "\n90 ккал", raw + "\nна порцию",
            "50 г продукта $raw", "100 мл $raw", "Пищевая ценность в 100 г продукта: $raw")) {
            assertNull(invalid, recoverMacroLine(invalid) { error("Unexpected retry") })
        }
    }

    @Test fun neitherAnAlteredDigitNorAnUnknownUnitMayFillTheTable() {
        for (bad in listOf(retry.removePrefix(heading), retry.replace("100 г", "100 т"),
            retry.replace("углеводы", "углев ды"), retry.replace("1,8", "18,0"),
            retry.replace("2,2 г", "2,2 мг"), retry + "\nper serving", retry + "\nна 100 мл",
            retry.replace("\n(28", "\nпорция\n(28"), retry.replace("\n(28", "\nстрока\n(28"))) {
            assertNull(bad, recoverMacroLine(raw) { if (it == 140) retry else bad })
            assertNull(bad, recoverMacroLine(raw) { bad })
        }
        assertNull(recoverMacroLine(raw) { retry.replace("115", "119") })
    }

    @Test fun mismatchedEnergyDoesNotReplaceVerifiedAmounts() {
        val partial = expected.copy(calories = null)
        for (other in listOf(retry.replace("28", "38"), retry.replace("115", "119"),
            retry.replace("115 кДж", "118 д"), retry.substringBefore("\n"))) {
            assertEquals(partial, recoverMacroLine(raw) { if (it == 140) retry else other })
        }
        assertEquals(partial, recoverMacroLine(raw) { retry.replace("28", "280") })
        assertEquals(partial, recoverMacroLine(raw) { retry.substringBefore("\n") })
        assertEquals(partial, recoverMacroLine(raw + "\n(18 ккал)") { retry })
    }
}
