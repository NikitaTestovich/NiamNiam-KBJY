package com.niamniam.kbjy.scanner

import org.junit.Assert.*
import org.junit.Test

class TableRegionTest {
    @Test fun requiresAlignedFragmentsOnConsecutiveLines() {
        val energy = line("): 990 КДж\n", 300, 600, 700)
        val grams = line("- 64,", 279, 620, 680)
        val lines = listOf(grams, energy)
        assertEquals(CropBox(0.0, .22, 1.0, .38), tableRegion(1000, 1000, lines))
        for (bad in listOf(listOf(energy), lines + energy, listOf(grams, energy.copy(text = "кДж")),
            listOf(energy, line("- 64,", 279)), listOf(energy, grams.copy(text = "64")),
            listOf(energy, line("- 64,", 220, 620, 680)))) {
            assertNull(tableRegion(1000, 1000, bad))
        }
    }

    @Test fun adjacentRussianTitlesAndDetachedEnergyUnitLocateAParagraphWithoutNumbers() {
        val heading = line("яиц, Пищевая ценность", 250)
        val energy = line("энергетическая ценность", 273)
        val kj = line("кДж", 274, 520, 560)
        val lines = listOf(heading, energy, kj)
        assertEquals(CropBox(0.0, .21, 1.0, .334), tableRegion(1000, 1000, lines))
        for (bad in listOf(lines.dropLast(1), lines + heading, lines + kj,
            listOf(heading, energy, kj.copy(text = "ккал")),
            listOf(heading, energy, line("кДж", 320)),
            listOf(heading, energy, line("кДж", 273, 10, 90)),
            listOf(line("Пищевая ценность", 190), energy, kj),
            listOf(line("Пищевая ценность", 300), energy, kj))) {
            assertNull(tableRegion(1000, 1000, bad))
        }
    }

    private fun line(text: String, y: Int, x: Int = 150, end: Int = 500) =
        TableLine(text, x, y, end, y + 20)

    @Test fun includesHeadingAndSeparateAmountsButNotUnrelatedParagraphs() {
        val lines = listOf(line("Ingredients", 25), line("Nutrition Facts", 300),
            line("per 100 g", 330), line("Protein", 370), line("4.5 g", 370, 640, 720),
            line("Carbohydrates", 410), line("9 g", 410, 640, 720), line("Storage", 850))
        val box = requireNotNull(tableRegion(1000, 1000, lines))
        assertTrue(box.left < .15 && box.right > .72 && box.top in .1..0.30 && box.bottom in .43..0.75)
    }

    @Test fun handlesRussianCompactLabelAndClipsPadding() {
        val box = requireNotNull(tableRegion(900, 600, listOf(line("На 100 г белки 5 г жиры 2 г углеводы 7 г", 0, 0, 890))))
        assertEquals(0.0, box.top, 0.0)
        assertEquals(1.0, box.right, 0.0)
        assertTrue(box.bottom < .5)
    }

    @Test fun avoidsCuttingOffSeparateColumnsInCloseUp() {
        val lines = listOf(line("Пищевая ценность", 30), line("Белки", 110),
            line("Жиры", 200), line("Углеводы", 300), line("Ккал", 390))
        assertEquals(CropBox.Full, tableRegion(900, 450, lines))
    }

    @Test fun nearlyFullTableKeepsTheEdgeThatSparseOcrMissed() {
        val rows = listOf(line("Белки 13 г", 60, 30, 380), line("Жиры 2 г", 100, 30, 380),
            line("Углеводы 72 г", 140, 30, 380), line("Энергетическая ценность 360 ккал", 180, 30, 380))
        assertEquals(CropBox.Full, tableRegion(500, 250, rows))
        assertEquals(CropBox(0.0, .16, .6, .96), tableRegion(700, 250, rows))
        assertEquals(CropBox(0.0, .10, .84, .60), tableRegion(500, 400, rows))
    }

    @Test fun retryKeepsTheHeadingOnAWideStripOfRunningText() {
        val strip = CropBox(.21, 0.0, 1.0, 1.0)
        val heading = "Per 100 g of product"
        assertEquals(CropBox.Full, keepStripHeading(906, 167, strip, heading))
        assertEquals(strip, keepStripHeading(906, 167, strip, "Average values"))
        assertEquals(strip, keepStripHeading(906, 167, strip, "$heading\nPer serving"))
        assertEquals(strip, keepStripHeading(520, 400, strip, heading))
        val smallBox = strip.copy(top = .18)
        assertEquals(smallBox, keepStripHeading(906, 167, smallBox, heading))
    }

    @Test fun englishHeadingSeparatesTableFromPrecedingParagraph() {
        val lines = listOf(line("Energy 322 kcal fat 20 g", 100), line("Nutrition Facts", 390),
            line("Protein 3 g", 440), line("Carbohydrates 5 g", 490))
        assertTrue(requireNotNull(tableRegion(900, 1000, lines)).top > .30)
    }

    @Test fun refusesIsolatedWordsAndDistantTables() {
        assertNull(tableRegion(1000, 1000, emptyList()))
        assertNull(tableRegion(1000, 1000, listOf(line("High protein", 300))))
        assertNull(tableRegion(1000, 1000, listOf(line("белки 3 г жиры 1 г", 40), line("fat 4 g protein 3 g", 910))))
    }
}
