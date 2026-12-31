package com.niamniam.kbjy.scanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LabelLineRecoveryTest {
    @Test fun fractionalKilojoulesRequireMatchingReadingsAndUnits() {
        val text = "Пищевая ценность 100 г\nЭнергетическая ценность: 264,4 кДж\n(62,8 ккал)"
        assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, 62.8, null, null, null),
            recoverPrintedLines(text, text.replace(',', '.')))
        for (retry in listOf(text.replace("264,4", "264,5"), text.replace("264,4", "2644"),
            text.replace("62,8", "52,8"), text.replace("кДж", "джо"), text.replace("100 г", "100 мл"))) {
            assertNull(retry, recoverPrintedLines(text, retry))
        }
    }

    @Test fun splitKilojoulesRequireIndependentAgreementBeforeKeepingCalories() {
        val label = ParsedLabel(LabelBasis.PER_100_GRAMS, null, 13.0, 6.0, 63.0)
        val first = "Пищевая ценность 100 г\nэнергетическая ценность-\n° 360 ккал / 15.10 кДж."
        val second = "энергетическая ценность-\n360 ккал / 15 10 кДж."
        assertEquals(label.copy(calories = 360.0), label.confirmCaloriesBesideSplitKj(first) { second })
        for (retry in listOf(second.replace("360", "361"), second.replace("15 10", "15 11"),
            second.replace("кДж", "ккал"), "$second\nна 100 мл", "$second\nна порцию")) {
            assertEquals(label, label.confirmCaloriesBesideSplitKj(first) { retry })
        }
        assertEquals(label, label.confirmCaloriesBesideSplitKj(first.replace("энергетическая ценность-", "хранить при")) {
            error("Unrelated quantities cannot start a second reading")
        })
        for (blocked in listOf(label.copy(protein = null), label.copy(fat = null), label.copy(carbs = null),
            label.copy(basis = LabelBasis.PER_SERVING), label.copy(calories = 355.0),
            label.copy(conflicts = setOf(LabelField.PROTEIN)), label.copy(carbs = 12.0))) {
            assertEquals(blocked, blocked.confirmCaloriesBesideSplitKj(first) { error("Unsafe retry") })
        }
        for (invalid in listOf(first.replace("15.10", "15"), first.replace("15.10", "10.10"),
            "$first\n90 ккал", "$first\nна порцию")) {
            assertEquals(label, label.confirmCaloriesBesideSplitKj(invalid) { error("Invalid energy") })
        }
        assertEquals(label, label.confirmCaloriesBesideSplitKj(first) { second.replace("15 10", "15") })
        assertEquals(label.copy(calories = 360.0), label.confirmCaloriesBesideSplitKj(first) { first })
    }

    private val food = "Пищевая ценнося 100г. продукта (среднее значение):\n" +
        "белка — 13,0; жира - 12,6; углеводы - 1,0г.\nЭнергетическая ценность: 690 кДж/165 ккал"
    private val drink = "Пищевся ценность 100 мл молока\nбелки 3,1 © жиры - 3,2 ‹\n" +
        "Энергетическая ценность (калорийность)\n100 мл молока: 250 кДж (60 ккал)."

    @Test fun requiresTheHeaderAndEnergyToBeVisibleAgainOnTheirOwnLines() {
        val lines = "Пищевая ценнос» ;, 100г. продукта (срелыее значение):\nЭнергетическая ценность: 690 кДж/165 ккал"
        assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, 165.0, 13.0, 12.6, 1.0),
            recoverPrintedLines(food, lines))
        assertEquals(ParsedLabel(LabelBasis.PER_100_MILLILITERS, 60.0, null, null, null),
            recoverPrintedLines(drink, "Пищевся ценность 100 мл молоко\n100 мл моложе: 250 кДж (60 ккал,"))
        for (retry in listOf("", lines.replace("100", "109"), lines.replace("г.", "мл"),
                lines.replace("690", "680"), lines.replace("165", "16,5"), lines + "\nна порцию",
                lines + "\n165 ккал", lines + "\nна 100 мл", lines.substringAfter('\n'))) {
            assertNull(retry, recoverPrintedLines(food, retry))
        }
    }

    @Test fun rejectsWeakSignalsBeforeSchedulingAnExtraPass() {
        assertNull(recoverPrintedLines("Масса 100 г", food))
        for (weak in listOf(food.replace("100", "109"), food.replace("Пищевая", "Масса"),
                food.replace("100г.", "100г2"), food.replace("100г.", "100г/мл"),
                food.replace("690", "суточная норма 690"), food.replace("690", "1690 кДж 690"),
                food.replace("ккал", "ккал2"), food + "\nper 100 ml", food + "\n100 мл",
                "Энергетическая ценность: 690 кДж/165 ккал\nПищевая ценность 100 г",
                food.replace("690", "69"), food.replace("165", "0"), food + "\nна 100 мл",
                food + "\nпорция 30 г", food + "\nper serving", food + "\n90 ккал",
                food.replace("кДж", "г"), food.replace("ккал", "кДж"), food.replace("165", "1 65"),
                food.replace("Энергетическая", "Массовая"))) {
            assertNull(weak, lineCandidate(weak))
        }
    }

    @Test fun leavesDamagedOrAmbiguousMacrosEmpty() {
        val energyOnly = ParsedLabel(LabelBasis.PER_100_GRAMS, 165.0, null, null, null)
        for (bad in listOf(food.replace("12,6", "126"), food.replace("13,0", "13 0"),
                food.replace("13,0", "73,0"), food.replace("1,0г.", "1,0%"),
                food.replace("жира", "белка"), food.replace("жира", "сахара"),
                food + "\nбелки 7 г", food.replace("13,0", "3,0"), food.replace("12,6", "<12,6"),
                "белка — 13,0; жира - 12,6; углеводы - 1,0г.\n" + food.replaceAfter('\n', "Энергетическая ценность: 690 кДж/165 ккал"))) {
            assertEquals(bad, energyOnly, recoverPrintedLines(bad, food))
        }
    }

    @Test fun isolatedDrinkRowMustConfirmBothDecimalAmountsWithoutGuessingTheThird() {
        val row = "белки - 3,1 © жиры - 3,2 ‹ утезоды - 47."
        val panel = drink.replace(drink.lines()[1], row)
        val repeat = "Белки - 3.1 Жиры - 3.2 Углеводы - 4.7 г"
        val partial = ParsedLabel(LabelBasis.PER_100_MILLILITERS, 60.0, 3.1, 3.2, null)
        assertEquals(partial, recoverPrintedLines(panel, drink) { repeat })
        assertEquals(partial, recoverPrintedLines(panel, drink) { "белки - 3.1 жиры - 3.2 < утеводы - 47;" })
        assertEquals(partial, recoverPrintedLines(panel, drink) { row })
        val clear = panel.replace(row, repeat)
        assertEquals(partial.copy(carbs = 4.7), recoverPrintedLines(clear, drink) { repeat })
        assertEquals(partial, recoverPrintedLines(clear, drink) { repeat.replace("4.7", "4.1") })
        assertEquals(partial, recoverPrintedLines(clear, drink) { repeat.replace("4.7", "47") })
        val energyOnly = partial.copy(protein = null, fat = null)
        for (bad in listOf("", repeat.replace("3.1", "31"), repeat.replace("3.1", "3.8"),
            repeat.replace("3.2", "3.7"), repeat.replace("3.2", "< 3.2"), repeat.replace("3.2", "3.2 < 5"),
            repeat.replace("3.2", "3.2 %"), repeat.replace("3.2", "3.2 мг"),
            repeat.replace("3.1", "3.1 8"), repeat.replace("Жиры", "Сахара"), "$repeat\n$repeat")) {
            assertEquals(bad, energyOnly, recoverPrintedLines(panel, drink) { bad })
        }
        for (bad in listOf("$panel\nБелки - 5,0 г", "$panel\nЖиры - 9,1 г", "$clear\nУглеводы - 7,1 г",
            panel.replace(row, "").plus("\n$row"), panel.replace("3,1", "3,1%"),
            panel.replace("3,1", "0,0"), panel.replace("3,2", "0,0"),
            panel.replace("3,2", "32,0"))) {
            assertEquals(bad, energyOnly, recoverPrintedLines(bad, drink) { error("Unnecessary OCR") })
        }
        assertNull(recoverPrintedLines(panel, drink.replace("60", "61")) { error("Unconfirmed energy") })
        val implausible = repeat.replace("4.7", "47.0")
        assertEquals(partial, recoverPrintedLines(panel.replace(row, implausible), drink) { implausible })
    }
}
