package com.niamniam.kbjy.scanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LabelParserTest {
    @Test fun splitsAnExplicitGramUnitFromTheNextNutrientName() {
        val header = "Пищевая ценность на 100 г продукта:\n"
        val result = LabelParser.parse(header + "Белки - 8,0 гжиры - 3.0 г;\n-590r.")
        assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, null, 8.0, 3.0, null), result)
        val joined = LabelParser.parse(header + "белки 8гжиры 3гуглеводы 59 г")
        assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, null, 8.0, 3.0, 59.0), joined)
        val notGrams = LabelParser.parse(header + "белки 8 мгжиры 3 г")
        assertNull(notGrams.protein)
        assertEquals(3.0, notGrams.fat)
    }

    @Test fun readsGramsWhenTheOatsNameTouchesThePrintedUnit() {
        val rows = "белки - 13,0 г,\nжиры - 6,0 г, углеводы - 64,0 г,\n" +
            "энергетическая ценность-\n360 кКал.!/ 1510 кДж."
        val expected = ParsedLabel(LabelBasis.PER_100_GRAMS, 360.0, 13.0, 6.0, 64.0)
        for (unit in listOf("г хлопьев", "гхлопьев")) {
            assertEquals(expected, LabelParser.parse("Пищевая ценность\n100 $unit: $rows"))
        }
        for (heading in listOf("Масса 100 гхлопьев:", "Пищевая ценность 100 мг хлопьев:",
            "Пищевая ценность 100 гхлопьев\nМасса:")) {
            assertNull(LabelParser.parse("$heading $rows").basis)
        }
    }

    @Test fun followsThePrintedGramUnitForThreeNamedAmountsOnly() {
        val header = "Пищевая\nценность (средние значения) в 100 г продукта, г: "
        val row = "белки - 12,0; жиры — 6,0;\nуглеводы — 62,0"
        val tail = "; пищевые волокна - 6,0. Энергетическая ценность (калорийность) -\n1530 кДж/ 360 ккал."
        assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, 360.0, 12.0, 6.0, 62.0),
            LabelParser.parse(header + row + tail))
        assertNull(LabelParser.parse("на 100 мл\n100 г продукта, г: $row").protein)
        assertNull(LabelParser.parse("на порцию\n100 г продукта, г: $row").fat)
        for (bad in listOf(header.replace(", г:", ":") + row, header + row.replace("6,0", "6 0"),
                header + row.replace("6,0", ""), header + row.replace("62,0", "62,0 %"),
                header + row.replace("62,0", "620"), header + row.replace("62,0", "92,0"),
                header + row.replace("62,0", "62,0 31,0"), header + row.replace("жиры", "белки"),
                header + row.replace("12,0", "<12,0"), header + row + "\nна порцию")) {
            val label = LabelParser.parse(bad)
            assertNull(bad, label.protein)
            assertNull(bad, label.fat)
            assertNull(bad, label.carbs)
        }
    }

    @Test fun associatesParenthesizedKcalWithItsPrintedColumnOnly() {
        val title = "Пищевая ценность 100 мл продукта\n"
        val row = "_ (калорийность), кДж (ккал) | 180 (45)."
        assertEquals(45.0, LabelParser.parse(title + row).calories)
        assertEquals(60.0, LabelParser.parse(title + "Энергетическая ценность, кДж (ккал) 250 (60)").calories)
        for (bad in listOf(row.replace("180", "18"), row.replace("45", "450"), row.replace("45", "0"),
                row.replace("180", "180,0 90"), row.replace("(45)", "45"), row.replace("кДж", "г"),
                row.replace("ккал", "кДж"), row.replace("калорийность", "суточная норма"),
                row + " 90 (22)", row + "\n" + row, row + "\nЭнергия 44 ккал", row + "\nна порцию")) {
            assertNull(bad, LabelParser.parse(title + bad).calories)
        }
    }

    @Test fun keepsRussianProductValuesSeparateFromAnEnglishServingPanel() {
        for ((unit, basis) in listOf("г" to LabelBasis.PER_100_GRAMS, "мл" to LabelBasis.PER_100_MILLILITERS)) {
            val russian = "Средние значения ей ценности в 100 $unit продукта: энергетическая\nценность 200 ккал, белки 9,5 г"
            assertEquals(ParsedLabel(basis, 200.0, 9.5, null, null), LabelParser.parse(russian))
            val english = "Nutrition Facts\nServing size 1 oz (30g)\nAmount Per Serving\nCalories 60"
            for (text in listOf("$russian\n$english", "$english\n$russian")) {
                assertEquals(ParsedLabel(null, null, null, null, null, setOf(LabelField.BASIS)), LabelParser.parse(text))
            }
        }
        assertNull(LabelParser.parse("В 100 г продукта: белки 9 г").basis)
        assertNull(LabelParser.parse("Ценности в 100 г продукта: содержание сахара 1 г").basis)
    }

    @Test fun linesUpThreeHeadingsWithTheirPrintedAmountsInAnyOrder() {
        val russian = "Пищевая ценность 100 г\nБелки | Жиры | Углеводы\n7,0 г | 2,0 г | 4,2 г\nЭнергия 62,8 ккал"
        assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, 62.8, 7.0, 2.0, 4.2), LabelParser.parse(russian))
        val english = "Per 100 ml\nFat Carbohydrates Protein\n0 g 14 g 2.5 g\nEnergy 65 kcal"
        assertEquals(ParsedLabel(LabelBasis.PER_100_MILLILITERS, 65.0, 2.5, 0.0, 14.0), LabelParser.parse(english))
    }

    @Test fun neverShiftsAnIncompleteOrAmbiguousRowToTheNextHeading() {
        val text = "на 100 г\nБелки | Жиры | Углеводы\n7 г | 2 г | 4 г"
        for (bad in listOf(text.replace("2 г", ""), text.replace("2 г", "2"), text.replace("2 г", "2 %"),
                text.replace("2 г", "<2 г"), text.replace("Жиры", "Белки"), text + " | 1 г",
                text.replace("на 100 г", "на 100 г на порцию"), text.replace("2 г", "2/0 г"),
                text.replace("7 г |", "7 г ||"))) {
            val label = LabelParser.parse(bad)
            assertNull(bad, label.protein)
            assertNull(bad, label.fat)
            assertNull(bad, label.carbs)
        }
    }

    @Test fun readsNutritionHeadingsWithPunctuationWrappedTextAndLongUnits() {
        val grams = listOf("Пищевая ценность (средние значения) в 100 г продукта",
            "Пищевая ценность:\n100 граммов", "в 100 г продукта содержится", "на 100 грамм",
            "Nutrition information: 100 g", "per: 100 grams")
        val drinks = listOf("Пищевая ценность* в 100 мл", "на 100 миллилитров",
            "Nutrition facts\nper 100 millilitres", "Per: 100 mL")
        val servings = listOf("на одну порцию", "на 1 порцию", "в одной порции", "per 1 serving")
        for ((basis, headings) in listOf(LabelBasis.PER_100_GRAMS to grams,
                LabelBasis.PER_100_MILLILITERS to drinks, LabelBasis.PER_SERVING to servings)) {
            for (heading in headings) {
                val label = LabelParser.parse("$heading\nЭнергия 80 ккал\nБелки 2,5 г")
                assertEquals(heading, ParsedLabel(basis, 80.0, 2.5, null, null), label)
            }
        }
    }

    @Test fun ignoresFalsePrefixesNetWeightAndDamagedQuantities() {
        for (falseHeader in listOf("pepper 100 g", "super serving", "на 100 г2", "Цена 100 граммов",
                "Nutrition information: package 100 g", "Пищевая ценность\nМасса нетто 100 г",
                "Пищевая ценность 1ОО г", "на 1006", "В 100 г упаковке", "на порционный пакет")) {
            assertNull(falseHeader, LabelParser.parse("$falseHeader\nБелки 5 г").basis)
        }
        val two = LabelParser.parse("на 1 порцию | на 100 граммов\nБелки 2,5 г 5 г\nЖиры 3 г")
        assertEquals(5.0, two.protein)
        assertNull(two.fat)
    }

    @Test fun neverUsesTheNumericSuffixOfAnOcrDamagedAmount() {
        val damaged = LabelParser.parse("на 100 г\nЭнергия 1240 кДж/ЗО0 ккал\nБелки З0 г\nЖиры О0 г\nУглеводы l4 г")
        assertNull(damaged.calories)
        assertNull(damaged.protein)
        assertNull(damaged.fat)
        assertNull(damaged.carbs)
        val valid = LabelParser.parse("на 100 мл\nЭнергия 0 кДж/0 ккал\nБелки 0 г\nЖиры 0,0 г\nУглеводы 1,4 г")
        assertEquals(ParsedLabel(LabelBasis.PER_100_MILLILITERS, 0.0, 0.0, 0.0, 1.4), valid)
    }

    @Test fun readsSplitEnergyPairWithoutMergingUnrelatedCalorieRows() {
        val header = "Пищевая ценность на 100 г\n"
        val pair = "Energy/Energija |1566 kJ (кДж) /\n- о КалорйнстьКалорийность 372 kcal (ккал)"
        assertEquals(372.0, LabelParser.parse(header + pair).calories)
        assertEquals(125.0, LabelParser.parse(header + "Энергия 523 кДж /\r\nКалорийность 125 ккал").calories)
        for (text in listOf(
            pair + "\nЭнергия 90 ккал",
            "Energy 1566 kJ /\nCalories per serving 90 kcal",
            "Energy 1566 kJ /\nКалорийность 90 ккал 372 ккал",
            "Energy 1566 kJ\nКалорийность 372 ккал",
            "Energy 1566 kJ /\nКалорийность 37 2 ккал",
        )) assertNull(text, LabelParser.parse(header + text).calories)
    }

    @Test fun damagedAmountInBilingualRowDoesNotShiftTheServingValueTo100Grams() {
        val label = LabelParser.parse("На100г Hat шматок\nProtein/Eiweils/ Wg/r 0,9g/r\nFat 2,6g/r")
        assertNull(label.protein)
        assertTrue(LabelField.PROTEIN in label.conflicts)
        assertEquals(2.6, label.fat)
        val reversed = LabelParser.parse("Per 100 g\nProtein 10g/г | ?g/г")
        assertNull(reversed.protein)
        assertTrue(LabelField.PROTEIN in reversed.conflicts)
    }

    @Test fun readsOnlyCompleteRowsWhenSliceAnd100GramColumnsArePrintedTogether() {
        val first = LabelParser.parse("Per 100 g | Per slice\nProtein 10g/г 0,9g/г\nFat 0,5g\nEnergy 350 kcal 30 kcal")
        assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, 350.0, 10.0, null, null, setOf(LabelField.FAT)), first)
        val second = LabelParser.parse("На ломтик | На 100 г\nБелки 0,9 г 10 г\nЖиры 0,5 г")
        assertEquals(10.0, second.protein)
        assertNull(second.fat)
    }

    @Test fun readsEnergyWhenTheTitleWrapsButDoesNotJoinUnrelatedLines() {
        val rows = "Пищевая ценность в 100 г\nБелки 13 г, жиры 7 г, углеводы 60 г, энергетическая"
        assertEquals(380.0, LabelParser.parse("$rows\nценность - 380 ккал / 1590 кДж").calories)
        assertNull(LabelParser.parse("$rows\nМасса 380 г").calories)
    }

    @Test fun labelWithJoinedUnitAndDamagedEnergyTitleKeepsOnlyExplicitValues() {
        val text = "Пищевая ценность на 100 гпродукта*: белки — 8,0 сжиры-3/0 г\n" +
            "Хнергетическая ценность Ha 100 г: 1240 кДж/300 ккал."
        val label = LabelParser.parse(text)
        assertEquals(LabelBasis.PER_100_GRAMS, label.basis)
        assertEquals(300.0, label.calories)
        assertNull(label.protein)
        assertNull(label.fat)
        assertNull(LabelParser.parse("масса нетто 100 гпродукта\n1240 кДж/300 ккал").basis)
        assertNull(LabelParser.parse("На 100 г\nСуточная потребность 8400 кДж/2000 ккал").calories)
        assertNull(LabelParser.parse("На 100 г\nЭнергия 120 ккал\nХнергетическая ценность 900 кДж/215 ккал").calories)
        assertNull(LabelParser.parse("На 100 г\nЭнергия 12/0 ккал").calories)
    }


    @Test fun brokenDecimalsCannotBecomeZerosOrSuffixes() {
        for (number in listOf("3/0", "3 / 0", "3 0", "3, 0", "3. 0")) {
            val label = LabelParser.parse("На 100 г\nБелки $number г\nЖиры 0 г\nУглеводы 7,5 г")
            assertNull(number, label.protein)
            assertEquals(0.0, label.fat)
            assertEquals(7.5, label.carbs)
        }
        assertEquals(300.0, LabelParser.parse("на 100 г\nЭнергетическая ценность 1240 кДж/300 ккал").calories)
    }

    @Test fun readsFoodAndDrinkHeadersWithoutUsingNetWeightOrFibre() {
        for (header in listOf("Пищевая ценность в 100 г продукта", "ПИЩЕВАЯ ЦЕННОСТЬ В 100 ГПРОДУКТА")) {
            val text = "$header\nБелки 13,0 г Жиры 6,5 г Углеводы 55 г пищевые волокна 10 г\nЭнергетическая ценность 360 ккал/1510 кДж"
            assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, 360.0, 13.0, 6.5, 55.0), LabelParser.parse(text))
        }
        for (header in listOf("Пищевая ценность 100 мл продукта", "Пищевая ценность в 100 мл*")) {
            val text = "$header\nЭнергетическая ценность (калорийность)\nа 27,4 кДж (13,6 ккал)"
            assertEquals(ParsedLabel(LabelBasis.PER_100_MILLILITERS, 13.6, null, null, null), LabelParser.parse(text))
        }
        for (header in listOf("Масса нетто 100 г", "Объем 100 мл", "Цена 100 г", "Пищевая ценность 100 граммовка")) {
            assertNull(LabelParser.parse("$header\nБелки 5 г").basis)
        }
        assertNull(LabelParser.parse("на 100 г\nЭнергия\nна порцию 50 ккал").calories)
    }

    @Test fun readsUsServingWithoutTreatingDailyAdviceOrFatSubtypesAsTotals() {
        val heading = "Nutrition Facts\nServing size 1 oz (30g)\nAmount Per Serving\n"
        val body = "\nTotal Fat 10g 13%\nSaturated Fat 6g\nTrans Fat 0g\nTotal Carbohydrate 15g\nProtein 3g\n2,000 calories a day"
        for (energy in listOf("Calories 170", "Calories\n170", "Calories 170 kcal")) {
            assertEquals(ParsedLabel(LabelBasis.PER_SERVING, 170.0, 3.0, 10.0, 15.0), LabelParser.parse(heading + energy + body))
        }
        for (energy in listOf("Calories 170 kJ", "Calories 170 340", "Calories 170%", "Calories from Fat 90")) {
            assertNull(LabelParser.parse(heading + energy + body).calories)
        }
        assertNull(LabelParser.parse("Per serving\nCalories 170").calories)
        assertNull(LabelParser.parse("Nutrition Facts\nPer 100 g\nCalories 170").calories)
        assertNull(LabelParser.parse(heading + "Saturated Fat 6g").fat)
        assertNull(LabelParser.parse(heading + "Calories 170\nCalories 200").calories)
    }

    @Test fun oneLineNeverBorrowsTheNextNutrientOrHeaderWeight() {
        val label = LabelParser.parse("ПИЩЕВАЯ ЦЕННОСТЬ 100 Г ПРОДУКТА: БЕЛКИ - 2.5, УГЛЕВОДЫ 149 Г.")
        assertEquals(LabelBasis.PER_100_GRAMS, label.basis)
        assertNull(label.protein)
        assertEquals(149.0, label.carbs)
        assertTrue(LabelIssue(LabelField.CARBS, IssueReason.RANGE) in reviewLabel(label))
        val joined = LabelParser.parse("100 гпродукта содержат:\nбелка - 11, РР- 0.18\nжира - 10 г, углеводов - 7 г.\nКалорийность - 122 ккал.")
        assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, 122.0, null, 10.0, 7.0), joined)
    }

    @Test fun recognizesNutritionHeadersWithoutPrepositionAndKeepsNetWeightSeparate() {
        for (header in listOf("100 г продукта содержат:", "Пищевая ценность 100 г продукта")) {
            val label = LabelParser.parse("$header\nбелка - 1 г\nжира - 10 г\nуглеводов - 7 г.\nКалорийность - 122 ккал.\nМасса нетто 220 г")
            assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, 122.0, 1.0, 10.0, 7.0), label)
        }
        assertNull(LabelParser.parse("Масса нетто 100 г продукта\nБелки 8 г").basis)
    }

    @Test fun distinguishesUnreadableHeadersFromAmbiguousOrValidOnes() {
        assertEquals(false, LabelParser.hasBasisHeader("на LOOT\nЭнергия 120 ккал"))
        assertEquals(true, LabelParser.hasBasisHeader("НА 100 Г"))
        assertEquals(true, LabelParser.hasBasisHeader("Per 100 ml"))
        assertEquals(true, LabelParser.hasBasisHeader("per serving and per 100 g"))
    }

    @Test fun parsesRussianPer100GramsWithDecimalComma() {
        val result = LabelParser.parse("Пищевая ценность на 100 г\nЭнергетическая ценность 120 ккал\nБелки 1,5 г\nЖиры 3 г\nУглеводы 20 г")
        assertEquals(LabelBasis.PER_100_GRAMS, result.basis)
        assertEquals(120.0, result.calories!!, 0.0)
        assertEquals(1.5, result.protein!!, 0.0)
        assertEquals(3.0, result.fat!!, 0.0)
        assertEquals(20.0, result.carbs!!, 0.0)
    }

    @Test fun doesNotTreatKilojoulesAsKilocaloriesOrGuessColumns() {
        val result = LabelParser.parse("на 100 мл на порцию\nЭнергия 500 кДж 60 ккал\nБелки 1 г")
        assertEquals(LabelBasis.PER_100_MILLILITERS, result.basis)
        assertNull(result.calories)
        assertNull(result.protein)
    }

    @Test fun readsPer100GramsFromTheFirstColumnAndIgnoresKilojoules() {
        val result = LabelParser.parse(
            """
            На 100 г     На порцию 50 г
            Энергия 840 кДж 200 ккал     420 кДж 100 ккал
            Белки 10 г     5 г
            Жиры 3,2 г     1,6 г
            Углеводы 20 г     10 г
            """.trimIndent()
        )
        assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, 200.0, 10.0, 3.2, 20.0), result)
    }

    @Test fun readsPer100MillilitersFromTheSecondColumnAndSkipsAnIncompleteRow() {
        val result = LabelParser.parse(
            """
            Per serving (200 ml)  __—sPer 100 ml
            Energy 90 kcal    45 kcal
            Protein 1 g    0.5 g
            Fat 0.1 g
            Carbohydrates 20 g    10 g
            """.trimIndent()
        )
        assertEquals(ParsedLabel(LabelBasis.PER_100_MILLILITERS, 45.0, 0.5, null, 10.0, setOf(LabelField.FAT)), result)
    }

    @Test fun doesNotReadColumnsWhenHeadersAreOnDifferentLinesOrRepeat() {
        for (header in listOf("Per 100 g\nPer serving", "Per 100 g  Per serving  Per serving", "Per 100 g  Per 100 ml")) {
            val result = LabelParser.parse("$header\nEnergy 200 kcal 100 kcal\nProtein 10 g 5 g")
            assertNull(result.basis)
            assertNull(result.calories)
        }
    }

    @Test fun ignoresANonFiniteAmountWithoutShiftingToTheServingColumn() {
        val huge = "9".repeat(400)
        val result = LabelParser.parse("Per 100 g  Per serving\nEnergy 200 kcal 100 kcal\nProtein $huge g 5 g")
        assertEquals(200.0, result.calories)
        assertNull(result.protein)
    }

    @Test fun missingAndAmbiguousValuesRemainEmpty() {
        val result = LabelParser.parse("per 100 ml\nEnergy 300 kJ\nProtein 2 g\nProtein 3 g\nFat unknown")
        assertEquals(LabelBasis.PER_100_MILLILITERS, result.basis)
        assertNull(result.calories)
        assertNull(result.protein)
        assertNull(result.fat)
        assertNull(result.carbs)
    }
    @Test fun neverUsesSugarAsTotalCarbsEvenWhenOcrJoinsRows() {
        assertNull(LabelParser.parse("На 100 г Углеводы из которых сахара 7 г").carbs)
        assertNull(LabelParser.parse("Per serving Carbohydrates (sugars) 5 g").carbs)
        assertEquals(14.5, LabelParser.parse("На 100 мл Углеводы 14,5 г в том числе сахар 3 г").carbs!!, 0.0)
        val columns = LabelParser.parse("Per serving Per 100 g\nCarbs 5 g 10 g of which sugars 1 g 2 g")
        assertEquals(10.0, columns.carbs!!, 0.0)
        assertNull(LabelParser.parse("Per serving Per 100 g\nCarbs 5 g sugars 2 g").carbs)
    }
    @Test fun neverSubstitutesFattyAcidsForUnreadableTotalFat() {
        val missing = LabelParser.parse("На 100 г\nxKMpbI — 48 г (в том числе\nнасыщенные жирные кислоты - 26,9 г)")
        assertNull(missing.fat)
        assertNull(LabelParser.parse("На 100 г\nНасыщенные жиры 2 г").fat)
        assertNull(LabelParser.parse("На 100 г\nТрансжиры 0,3 г").fat)
        assertEquals(48.0, LabelParser.parse("На 100 г Жиры 48 г насыщенные жирные кислоты 26,9 г").fat!!, 0.0)
        assertEquals(5.0, LabelParser.parse("На 100 г Жиры 5 г, в том числе насыщенные 1 г").fat!!, 0.0)
    }
}
