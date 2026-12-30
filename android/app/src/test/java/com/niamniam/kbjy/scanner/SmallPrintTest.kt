package com.niamniam.kbjy.scanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SmallPrintTest {
    private val food = "рег 100g\nEnergy 120 kcal\nProtein 5g\nFat3g\nCarbohydrates 20 g"
    private val drink = "Ha 100 mn\nЭнергия 45 ккал\nБелки 0,5 г\nЖиры 0,1 г\nУглеводы 10,2 г"
    private val table = "Nutrition рег 100g per serving\nEnergy 200 kcal 100 kcal\nProtein 10g 59\nFat 8g 4g\nCarbohydrates 22g 119"
    private val clear = table.replace("рег", "per").replace("59", "5g").replace("119", "11g")

    @Test fun requiresThePrintedUnitAndTheSameFourAmounts() {
        val english = food.replace("рег", "per")
        assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, 120.0, 5.0, 3.0, 20.0),
            recoverSmallPrint(food) { language, _ -> assertEquals("eng", language); english })
        val russian = drink.replace("Ha 100 mn", "на 100 мл")
        assertEquals(ParsedLabel(LabelBasis.PER_100_MILLILITERS, 45.0, 0.5, 0.1, 10.2),
            recoverSmallPrint(drink) { language, _ -> assertEquals("rus", language); russian })
        for (retry in listOf(english.replace("100g", "100ml"), english.replace("Fat3g", "Fat 8g"),
            english.replace("Protein", "Sugar"), english + "\nPer serving", food, ""))
            assertNull(retry, recoverSmallPrint(food) { _, _ -> retry })
        assertNull(recoverSmallPrint(drink) { _, enlarged -> if (enlarged) russian.replace("0,5", "5") else russian })
    }

    @Test fun twoColumnsRequireSameOrderAndUnchangedPerHundredValues() {
        val expected = ParsedLabel(LabelBasis.PER_100_GRAMS, 200.0, 10.0, 8.0, 22.0)
        assertEquals(expected, recoverSmallPrint(table) { _, enlarged ->
            if (enlarged) clear.replace(" per serving", " __sper serving") else clear.replace("11g", "lig")
        })
        for (retry in listOf(clear.replace("per 100g per serving", "per serving per 100g"),
            clear.replace("200 kcal 100 kcal", "100 kcal 200 kcal"), clear.replace("4g", "7g"),
            clear.replace("22g", "2.2g"), clear.replace("11g", ""), clear.replace(" per serving", "")))
            assertNull(retry, recoverSmallPrint(table) { _, _ -> retry })
        assertNull(recoverSmallPrint(table) { _, enlarged -> if (enlarged) clear else clear.replace("8g", "9g") })
    }

    @Test fun skipsCleanHeadersUnrelatedWeightsMissingUnitsAndExtraColumns() {
        for (original in listOf(clear, "net 100g", food.replace("рег", "per"), drink.replace("mn", "г"),
            food.replace("Fat3g", "Fat Зg"), food.replace("5g", "5"), table + "\nFat 0g",
            table.replace("4g", "4g 2g"), table.replace("per serving", "per portion")))
            assertNull(original, recoverSmallPrint(original) { _, _ -> error("unnecessary OCR") })
    }
}
