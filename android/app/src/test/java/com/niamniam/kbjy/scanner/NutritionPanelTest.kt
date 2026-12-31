package com.niamniam.kbjy.scanner

import org.junit.Assert.*
import org.junit.Test

class NutritionPanelTest {
    private val amino = TableLine("Аминокислотный состав, мг на 100 г сухого продукта", 586, 281, 992, 313)
    private val product = TableLine("100 г продукта", 238, 189, 400, 216)
    private val caption = TableLine("ценность (калорийность):", 213, 370, 436, 400)
    private val kcal = TableLine("380 ккал", 267, 405, 409, 450)
    private val full = listOf(amino, product, caption, kcal)

    @Test fun excludesTheOtherTableOnEitherSideAndKeepsTheWholeNutritionPanel() {
        val lines = full + TableLine("белка 80%", 170, 70, 315, 97)
        assertEquals(PixelCrop(0, 162, 554, 495), nutritionBesideAmino(1000, 953, lines))
        assertEquals(CropBox(0.0, 162.0 / 953, .554, 495.0 / 953), tableRegion(1000, 953, lines))
        val mirrored = lines.map { it.copy(left = 1000 - it.right, right = 1000 - it.left) }
        assertEquals(PixelCrop(446, 162, 1000, 495), nutritionBesideAmino(1000, 953, mirrored))
    }

    @Test fun ambiguousOrOverlappingTablesDoNotGetACombinedCrop() {
        for (invalid in listOf(full + amino, full + product, full + caption, full + kcal,
            full - product, full - caption, full - kcal, full - amino + amino.copy(left = 315),
            full - amino + amino.copy(left = 450), full - amino + amino.copy(top = 170),
            full - amino + amino.copy(bottom = 390), full - kcal + kcal.copy(top = 370),
            full - kcal + kcal.copy(top = 500, bottom = 545), full - kcal + kcal.copy(left = 500, right = 530),
            full - product + product.copy(left = 10, right = 110))) {
            assertNull(invalid.toString(), tableRegion(1000, 953, invalid))
        }
        assertNull(nutritionBesideAmino(1000, 953, full - amino))
    }

    private val title = TableLine("ценность 100 г продукта", 200, 22, 663, 69)
    private val fat = TableLine("жиры —", 367, 110, 468, 134)
    private val carbs = TableLine("Углеводы -", 623, 109, 786, 132)
    private val fatValue = TableLine("ОТ", 364, 139, 475, 182)
    private val carbValue = TableLine("2,0 г", 648, 138, 771, 180)
    private val label = caption.copy(left = 183, top = 208, right = 719, bottom = 239)
    private val energy = TableLine("1600 кДж/380 ккал", 190, 243, 674, 295)
    private val panel = listOf(title, fat, carbs, fatValue, carbValue, label, energy)
    private val reading = PanelReading(1600, 380, 5.5, 2.0)
    private val protein = TableLine("Белки -", 100, 114, 208, 138)
    private val proteinValue = TableLine("80,0 г", 116, 145, 237, 196)

    private fun readWithProtein(first: List<TableLine>, second: List<TableLine> = first) =
        confirmNutritionPanel(380) { width ->
            val extra = if (width == 165) first else second
            readNutritionPanel(panel + extra) { "5.5 г" }
        }

    @Test fun requiresThePrintedProteinHeadingAndGramsOnBothPasses() {
        val clear = listOf(protein, proteinValue)
        val expected = ParsedLabel(LabelBasis.PER_100_GRAMS, 380.0, 80.0, 5.5, 2.0)
        assertEquals(expected, readWithProtein(clear, listOf(proteinValue.copy(text = "80.0г"), protein)))
        assertEquals(expected.copy(protein = 12.5), readWithProtein(listOf(protein, proteinValue.copy(text = "12,5 г"))))
        val partial = expected.copy(protein = null)
        for (text in listOf("80%", "80 мг", "80", "8,0 г", "99,0 г", "За г", "38:7 г", "299 г", "2.9 г")) {
            assertEquals(text, partial, readWithProtein(clear, listOf(protein, proteinValue.copy(text = text))))
        }
        assertEquals(partial, readWithProtein(listOf(protein, proteinValue.copy(text = "99,0 г"))))
        assertEquals(partial, readWithProtein(clear, emptyList()))
        assertEquals(partial, readWithProtein(emptyList(), clear))
    }

    @Test fun ignoresPercentagesFoldNoiseAndValuesOutsideTheProteinColumn() {
        val partial = ParsedLabel(LabelBasis.PER_100_GRAMS, 380.0, null, 5.5, 2.0)
        for (column in listOf(
            listOf(protein.copy(text = "белка 80%"), proteinValue),
            listOf(protein.copy(text = "Хх \\ бе,"), proteinValue.copy(text = "За г")),
            listOf(protein, protein, proteinValue), listOf(protein, proteinValue, proteinValue),
            listOf(protein.copy(top = 20, bottom = 54), proteinValue),
            listOf(protein.copy(top = 72, bottom = 98), proteinValue),
            listOf(protein.copy(left = 160, right = 400), proteinValue),
            listOf(protein, proteinValue.copy(left = 240, right = 330)),
            listOf(protein, proteinValue.copy(top = 188, bottom = 202)),
            listOf(protein, proteinValue.copy(top = 120, bottom = 136)),
            listOf(protein, proteinValue.copy(right = 366)),
        )) assertEquals(column.toString(), partial, readWithProtein(column))
    }

    @Test fun confirmsOnlyPrintedValuesWithoutInferringProteinFromThePackaging() {
        val raw = "белка 80%\nценность (Калорийность):\n1600 кДж/380 ккал"
        val result = confirmNutritionPanel(requireNotNull(panelCalories(raw))) { width ->
            readNutritionPanel(panel.reversed()) {
                assertEquals(LabelCell(344, 129, 495, 192), it)
                if (width == 165) "5.5г" else "5,5 Г"
            }
        }
        assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, 380.0, null, 5.5, 2.0), result)
        assertNull(panelCalories("380 ккал"))
        assertNull(panelCalories("$raw\n150 ккал"))
        assertNull(panelCalories(raw.replace("380", "0")))
        assertNull(panelCalories(raw.replace("380", "1380")))
    }

    @Test fun noRetryForConflictsWrongColumnsOrExtraValues() {
        for (invalid in listOf(panel + amino, panel + title, panel + energy, panel + label, panel + carbValue,
            panel + fat, panel + carbs, panel + title.copy(text = "на порцию"),
            panel + title.copy(text = "per 50 g"), panel + title.copy(text = "на 50 г"),
            panel - title + title.copy(text = "100 г продукта / 100 г продукта"),
            panel - title + title.copy(text = "100 мл продукта"), panel - energy + energy.copy(text = "1600 кДж/38 ккал"),
            panel - energy + energy.copy(text = "380 ккал"), panel - energy + energy.copy(text = "1600 кДж/380,1 ккал"),
            panel - energy + energy.copy(top = 230), panel - energy + energy.copy(left = 740, right = 860),
            panel - label + label.copy(left = 685, right = 770),
            panel - carbValue + carbValue.copy(text = "2 мг"), panel - carbValue + carbValue.copy(text = "20 г"),
            panel - fatValue + fatValue.copy(right = 660), panel - fatValue + fatValue.copy(right = 644),
            panel - carbs + carbs.copy(left = 420), panel - fat + fat.copy(top = 20),
            panel - fat + fat.copy(top = 80, bottom = 105), panel - carbs + carbs.copy(top = 80, bottom = 105))) {
            assertNull(invalid.toString(), readNutritionPanel(invalid) { error("Unexpected retry") })
        }
    }

    @Test fun aDamagedOrMisalignedFatCellNeverStealsCarbohydrates() {
        val partial = reading.copy(fat = null)
        for (invalid in listOf(panel - fatValue, panel + fatValue, panel - fatValue + fatValue.copy(text = "55 г"),
            panel - fatValue - carbValue + carbValue.copy(left = 600) + fatValue.copy(right = 605),
            panel - fatValue - carbValue + carbValue.copy(left = 600) + fatValue.copy(right = 590),
            panel - fatValue + fatValue.copy(top = 181, bottom = 206),
            panel - fatValue + fatValue.copy(bottom = 205))) {
            assertEquals(partial, readNutritionPanel(invalid) { error("Unsafe cell") })
        }
        assertEquals(reading, readNutritionPanel(panel - fatValue + fatValue.copy(text = "5,5 г")) { error("Retry") })
        assertEquals(partial, readNutritionPanel(panel) { "55 г" })
    }

    @Test fun requiresAgreementAcrossPassesAndOriginalCalories() {
        assertNull(confirmNutritionPanel(381) { reading })
        assertNull(confirmNutritionPanel(380) { null })
        for (other in listOf(null, reading.copy(kj = 1610), reading.copy(kcal = 381), reading.copy(carbs = 20.0))) {
            assertNull(confirmNutritionPanel(380) { if (it == 165) reading else other })
        }
        assertNull(confirmNutritionPanel(380) { reading.copy(fat = 99.0) })
        val partial = ParsedLabel(LabelBasis.PER_100_GRAMS, 380.0, null, null, 2.0)
        assertEquals(partial, confirmNutritionPanel(380) { if (it == 165) reading else reading.copy(fat = 5.8) })
        assertEquals(partial, confirmNutritionPanel(380) { reading.copy(fat = null) })
    }
}
