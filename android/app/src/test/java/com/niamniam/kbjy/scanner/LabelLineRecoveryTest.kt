package com.niamniam.kbjy.scanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LabelLineRecoveryTest {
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
}
