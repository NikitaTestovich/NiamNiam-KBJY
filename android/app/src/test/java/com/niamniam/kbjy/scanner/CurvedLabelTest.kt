package com.niamniam.kbjy.scanner

import org.junit.Assert.*
import org.junit.Test

class CurvedLabelTest {
    private val raw = "Пищевая ценно\nхира 22.2 г, белка — 6,1 г, углеводов — 3,5 г.\n985 КДХ/2ЗВ ккал"
    private val header = "Пищевая ценность в 100 г"
    private val text = "$header\nжира = 22,2 г, белка — 6,1 г, углеводов — 3,5 г. " +
        "Энергетическая ценность\n985 кДж/238 ккал."

    @Test fun requiresTwoMatchingReadingsAndAnExplicitUnit() {
        val expected = ParsedLabel(LabelBasis.PER_100_GRAMS, 238.0, 6.1, 22.2, 3.5)
        assertEquals(expected, recoverCurvedLabel(raw) { width ->
            if (width == 3160) text else text.replace("=", "—").replace("22,2", "22.2").replace("кДж", "кдДж")
        })
        for (invalid in listOf("Пищевая ценность в 100", "100 г", "$header на порцию",
            header.replace("100 г", "100 мл"), header.replace("100", "1100"))) {
            assertNull(invalid, recoverCurvedLabel(raw) { if (it == 3160) text else text.replace(header, invalid) })
        }
    }

    @Test fun rejectsCompetingColumnsDamagedDecimalsAndEnergyDisagreements() {
        for (bad in listOf(text + " per serving", "$text на 100 мл", "$text 50 ккал",
            text.replace("жира", "насыщенного жира"), text.replace("жира", "сахара"), text.replace("22,2", "2,2"),
            text.replace("3,5", "35"), text.replace("985", "986"), text.replace("238", "239"))) {
            assertNull(bad, recoverCurvedLabel(raw) { if (it == 3160) text else bad })
        }
        assertNull(recoverCurvedLabel(raw) { text.replace("кДж", "кдДж") })
        assertNull(recoverCurvedLabel(raw) { text.replace("Энергетическая ценность", "") })
        assertNull(recoverCurvedLabel(raw.replace("6,1", "6,7")) { text })
        assertNull(recoverCurvedLabel(raw.replace("2ЗВ", "239")) { text })
        assertNull(recoverCurvedLabel(raw) { text.replace("985", "200") })
    }

    @Test fun unrelatedOrAmbiguousTextDoesNotRequestAnotherRead() {
        for (other in listOf("", "Масса 100 г", raw.replace("белка", "сахара"), "$raw на порцию",
            "$raw per 100 ml", "$raw 15 ккал", "$raw суточной нормы")) {
            assertNull(recoverCurvedLabel(other) { error("Unexpected OCR for $other") })
        }
    }
}
