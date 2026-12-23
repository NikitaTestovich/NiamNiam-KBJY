package com.niamniam.kbjy.scanner

import org.junit.Assert.*
import org.junit.Test

class LabelCellsTest {
    private val horizontal = listOf("Пищевая ценность 100 г продукта", "Белки\n7,0 г", "Жиры\n3,5 г",
        "Углеводы —\n(в т.ч. сахароза)\n13,0г (10,0 г)", "Энергетическая ценность 469,5 кДж\n(калорийность) (111,5 ккал)")
    private val rows = listOf("Пищевая ценность продукта", "на 100 г", "Энергетическая ценность", "2196 кДж\n527 ккал",
        "Жиры\nиз которых насыщенные", "34 г\n2,4 г", "Углеводы\nиз которых сахара", "48 г\n<0,5 г",
        "Пищевые волокна", "4,1 г", "Белки", "5,2 г", "Соль", "2,2 г")
    private fun List<String>.with(index: Int, text: String) = toMutableList().apply { set(index, text) }
    private fun cells(a: List<String>, b: List<String> = a, wide: Boolean = true) =
        confirmedLabelCells(wide, a, b)

    @Test fun followsNamesInAnyOrderAndExcludesSugarInParentheses() {
        val wanted = ParsedLabel(LabelBasis.PER_100_GRAMS, 111.5, 7.0, 3.5, 13.0)
        assertEquals(wanted, cells(horizontal, horizontal.map { it.replace(',', '.') }))
        val swapped = horizontal.with(1, horizontal[2]).with(2, horizontal[1])
        assertEquals(wanted, cells(swapped))
        assertEquals(wanted, cells(horizontal.with(3, "Углеводы\n13 г")))
        assertNull(cells(horizontal, swapped))
        assertNull(cells(horizontal, horizontal.dropLast(1)))
        assertNull(cells(horizontal.drop(1)))
        assertNull(cells(horizontal, horizontal.with(1, "Белки\n70 г")))
    }

    @Test fun rejectsUnconfirmedUnitsDamagedDecimalsAndImplausibleTotals() {
        for (invalid in listOf("Белки 7,0", "Белки -7 г", "Белки 0 г", "Белки 7 0 г",
                "Белки 7Юг", "Белки <7 г", "Белки 7,0 %", "Белки 70 г", "Белки 102 г",
                "Белки 7,0 г 3,5 г", "Белки г", "Белки 7,0 г (3 г)", "Жиры 7 г", "Прочее 7 г")) {
            assertNull(invalid, cells(horizontal.with(1, invalid)))
        }
        for (invalid in listOf("на порцию", "на 100 мл", "масса нетто 100 г", "на 100 г на порцию")) {
            assertNull(cells(horizontal.with(0, invalid)))
        }
        for (energy in listOf("111,5 ккал", "Энергия 469 кДж 1115 ккал", "111,5 ккал 460 кДж 55 ккал",
                "469,5 кДж (11 ккал)", "469,5 кДж (1 11,5 ккал)", "460 кДж 0 ккал")) {
            assertNull(cells(horizontal.with(4, energy)))
        }
        assertNull(cells(horizontal.with(3, "Углеводы (сахара)\n(10 г)")))
        assertNull(cells(horizontal.with(3, "Углеводы\n13 г (10 г)")))
        assertNull(cells(horizontal.with(3, "Углеводы на порцию\n13 г")))
    }

    @Test fun pairsNamesWithTheSamePhysicalRowInBothPasses() {
        val wanted = ParsedLabel(LabelBasis.PER_100_GRAMS, 527.0, 5.2, 34.0, 48.0)
        assertEquals(wanted, cells(rows, wide = false))
        assertEquals(wanted, cells(rows.with(4, "Жиры").with(5, "34 г"), wide = false))
        assertEquals(wanted.copy(protein = null), cells(rows, rows.with(11, "52 г"), false))
        assertEquals(wanted.copy(fat = null), cells(rows.with(5, "2,4 г"), wide = false))
        assertEquals(wanted.copy(carbs = null), cells(rows.with(7, "<0,5 г"), wide = false))
        assertEquals(wanted.copy(carbs = null), cells(rows.with(7, "48 г\n52 г"), wide = false))
        assertEquals(wanted.copy(calories = null), cells(rows.with(3, "2196 кДж"), wide = false))
        assertNull(cells(rows.with(1, "на порцию"), wide = false))
        assertNull(cells(rows.with(0, "Масса нетто"), wide = false))
        assertNull(cells(rows.with(10, "Жиры"), wide = false))
        assertNull(cells(rows.with(12, "на порцию"), wide = false))
        assertNull(cells(rows.dropLast(1), wide = false))
        assertNull(cells(emptyList(), wide = false))
        assertNull(cells(rows.with(11, "52 г"), wide = false))
    }

    @Test fun doesNotUseAnAmountFromANeighbourOrTheOnlySurvivingSubrow() {
        for (label in listOf("Насыщенные жиры", "Жиры из которых насыщенные", "Жиры повреждено")) {
            val labelOnly = cells(rows.with(3, "").with(4, label).with(5, "2,4 г"), wide = false)
            assertEquals(48.0, labelOnly?.carbs)
            assertNull(labelOnly?.fat)
        }
        for (value in listOf("48 г\n0,5 г\n2 г", "48 г\n?", "48 г\n50 г", "48 г\n<55 г")) {
            assertNull(cells(rows.with(7, value), wide = false)?.carbs)
        }
        assertNull(cells(rows.with(6, "Углеводы").with(7, "48 г\n12 г"), wide = false)?.carbs)
        assertNull(cells(rows.with(11, "5,2 г\n0,3 г"), wide = false)?.protein)
        assertNull(cells(rows.with(1, "на 50 г"), wide = false))
        assertNull(cells(rows, rows.with(1, "На 100 мл"), false))
        assertNull(cells(rows + rows, wide = false))
        assertNull(cells(rows.map { if (it.contains(" г") && !it.startsWith("на")) "" else it }
            .with(3, ""), wide = false))
        assertNull(cells(horizontal.with(1, "из них Белки 7 г")))
        assertNull(cells(horizontal.with(1, "Белки 7,0 г"), horizontal.with(2, "Жиры 35 г")))
        assertNull(cells(horizontal.with(4, "Энергия 450 кДж 111,5 ккал 111,5 ккал")))
    }
}
