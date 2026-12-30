package com.niamniam.kbjy.scanner

import org.junit.Assert.*
import org.junit.Test

class WrappedEnergyTest {
    @Test fun locatesGramsImmediatelyBeforeTheEnergyHeading() {
        val grams = TableLine("г.", 520, 123, 546, 150)
        val title = TableLine("Энергетическая", 600, 110, 870, 170)
        val words = listOf(grams, title)
        assertEquals(TableLine("", 0, 100, 580, 180), wrappedCarbRegion(words, 300))
        for (bad in listOf(words + title, listOf(title), listOf(grams.copy(text = "мг"), title),
            listOf(grams.copy(right = 595), title), listOf(grams.copy(bottom = 100, top = 70), title),
            listOf(grams.copy(right = 405, left = 390), title))) {
            assertNull(wrappedCarbRegion(bad, 300))
        }
        assertNull(wrappedCarbRegion(words, 175))
    }

    @Test fun onlyAddsCarbsFromTwoMatchingCompleteGramReadings() {
        val label = ParsedLabel(LabelBasis.PER_100_GRAMS, 200.0, 4.2, 7.1, null)
        val first = "_ углеводы - 30,5 г."
        val second = "г _ Углеводы — 30.5 г.\n"
        assertEquals(label.copy(carbs = 30.5), label.withWrappedCarbs { if (it == 160) first else second })
        for (bad in listOf("углеводы - 30,6 г", "углеводы - 30,5 мг", "сахар - 30,5 г",
            "из них углеводы - 30,5 г", first + " 3", first + " на порцию", "углеводы - 305 г")) {
            assertEquals(label, label.withWrappedCarbs { if (it == 160) first else bad })
        }
        assertEquals(label, label.withWrappedCarbs { "углеводы - 91,0 г." })
        val partial = label.copy(fat = null)
        assertEquals(partial, partial.withWrappedCarbs { error("unexpected read") })
    }

    @Test fun fillsFatOnlyFromTwoMatchingNamedGramAmountsOnTheProteinLine() {
        val primary = "(средние значения) 100 г продукта: белки - 4,2 Гры\nЭнергетическая ценность 840 кДж (200 ккал)."
        val first = primary.replace("Гры", "г, жиры - 7,1 г.").replace("Энергетическая ценность", "\n...")
        val second = primary.replace("Гры", "г. жиры -7.1 г. -").replace("\n", "\n\n")
        val reads = mutableListOf<Int>()
        val result = recoverWrappedEnergy(primary) { reads += it; if (reads.size == 1) first else second }
        assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, 200.0, 4.2, 7.1, null), result)
        assertEquals(2, reads.size)
        assertNull(recoverWrappedEnergy(primary) { first })
        assertNull(recoverWrappedEnergy(primary) { first.replace("\n\n", "\nсахар 4 г\n") })
        for (bad in listOf(second.replace("7.1", "7.2"), second.replace("г. -", "мг"),
            second.replace("жиры", "сахар"), second.replace("7.1", "97.1"), second.replace("7.1", "71"))) {
            assertNull(recoverWrappedEnergy(primary) { if (it == 130) first else bad }?.fat)
        }
        assertNull(recoverWrappedEnergy(primary.replace("Гры", "г, жиры - 7,2 г.")) { second }?.fat)
    }

    @Test fun requiresConsistentPrintedEnergyAndProteinAcrossThreeReads() {
        val primary = "(средние значения) 100 г продукта: белки - 4,2 Гры\nЭнергетическая ценность 840 кДж (200 ккал)."
        val repeat = primary.replace("Гры", "г. жиры").replace("ккал", "ккап")
        assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, 200.0, 4.2, null, null),
            recoverWrappedEnergy(primary) { repeat })
        for (bad in listOf(repeat.replace("840", "841"), repeat.replace("200", "201"),
            repeat.replace("4,2", "4,1"), repeat.replace("г. жиры", "мг"), repeat.replace("100", "50"),
            repeat + " на порцию", repeat + " 42 ккал", repeat.replace("\n", "\n\n"))) {
            assertNull(recoverWrappedEnergy(primary) { if (it == 130) repeat else bad })
        }
        assertNull(recoverWrappedEnergy(repeat) { repeat })
        assertNull(recoverWrappedEnergy(primary.replace("840", "640")) { repeat.replace("840", "640") })
    }
}
