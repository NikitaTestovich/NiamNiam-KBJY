package com.niamniam.kbjy.scanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServingColumnsTest {
    @Test fun invalidServingSizeCannotDisableColumnChecksOnRowsWithExplicitUnits() {
        val rows = "\nEnergy 200 kcal 100 kcal\nProtein 10 g 5 g\nFat 8 g 4 g\nCarbs 22 g 11 g"
        val conflict = ParsedLabel(null, null, null, null, null, setOf(LabelField.BASIS))
        for (title in listOf("На 100 г | На порцию 50 мл", "На порцию (50 г) | На 100 мл",
            "Per serving (50 ml) | Per 100 g", "Per 100 ml | Per serving (50 g)",
            "Per 100 g | Per serving 0 g", "На 100 г | На порцию (5О г)",
            "Per 100 ml | Per serving (50 mg)", "На 100 г | На порцию 50",
            "На 100 г | На порцию 50 г / 60 мл", "Per 100 g | Per serving -50 g")) {
            assertEquals(title, conflict, LabelParser.parse(title + rows))
        }
        val valid = ParsedLabel(LabelBasis.PER_100_GRAMS, 200.0, 10.0, 8.0, 22.0)
        assertEquals(valid, LabelParser.parse("Per 100 g | Per serving" + rows))
        assertEquals(valid, LabelParser.parse("На 100 г | На порцию (50,0 г)" + rows))
        assertEquals(valid, LabelParser.parse("Per 100 g | Per serving: 50 g |" + rows))
    }

    @Test fun loneServingHeadingCannotAssignValuesFromASecondColumn() {
        for (pair in listOf("Energy 200 kcal 100 kcal", "Fat 8 g 4 g")) {
            val label = LabelParser.parse("Per serving\n$pair\nProtein 10 g\nCarbs 22 g")
            assertNull(label.basis)
            assertEquals(true, LabelField.BASIS in label.conflicts)
            assertEquals(listOf(null, null, null, null), listOf(label.calories, label.protein, label.fat, label.carbs))
        }
        assertEquals(ParsedLabel(LabelBasis.PER_SERVING, 100.0, 5.0, 4.0, 11.0),
            LabelParser.parse("Per serving\nEnergy 420 kJ / 100 kcal\nProtein 5 g\nFat 4 g\nCarbs 11 g sugars 3 g"))
    }

    @Test fun readsBothEnergyPairsWithSharedSlashUnits() {
        assertEquals(200.0, parse("Энергия, ккал/кДж | 200/840 | 100/420").calories)
        assertEquals(62.8, parse("Энергия, ккал (кДж) 62,8 (264,4) 31,4 (132,2)").calories)
        assertEquals(45.0, LabelParser.parse("Per serving (250 ml) | Per 100 ml\n" +
            "Energy (kcal/kJ) 113 / 473 45 / 188").calories)
        assertNull(parse("Energy (kcal/kJ) 200/840 420/100").calories)
        assertEquals(200.0, parse("Энергия, кДж/ккал | 840/200 | 420/100").calories)
        assertEquals(45.0, LabelParser.parse("Per serving (250 ml) | Per 100 ml\n" +
            "Energy (kJ/kcal) 473 / 113 188 / 45").calories)
        assertEquals(0.0, parse("Энергия, кДж (ккал) 0 (0) 0 (0)").calories)
        for (row in listOf("Energy (kJ/kcal) 840/200 42/100", "Energy (kJ/kcal) 840/200 420",
            "Energy (kJ/kcal) 840/200 420/100 10%", "Energy (kcal/kJ) 840/200 420/100"))
            assertNull(row, parse(row).calories)
    }

    @Test fun rejectsContradictoryExplicitKilojoulesEvenWhenCaloriesScale() {
        for (row in listOf("Energy 84 kJ / 200 kcal 420 kJ / 100 kcal",
            "Энергия 840 кДж 200 ккал | 42 кДж 100 ккал",
            "Energy 840 kJ / 200 kcal 100 kcal")) {
            val label = parse("$row\nProtein (g) 10 5")
            assertNull(row, label.calories)
            assertEquals(setOf(LabelField.CALORIES), label.conflicts)
            assertEquals(10.0, label.protein)
        }
    }

    private val header = "На 100 г | На порцию (50 г)"
    private fun parse(row: String) = LabelParser.parse("$header\n$row")

    @Test fun englishRetryMustConfirmTwoColumnsAndAllFourRows() {
        val rows = "\nEnergy (kcal) 200 100\nProtein(g) 10 5\nFat(g) 8 4\nCarbohydrates (g) 22 11"
        val damaged = "Per 100g Рег serving (50 д)"
        val clear = "Per 100g Per serving (50 g)"
        fun retry(first: String, second: String) = parseLabelWithRetry(first, { second }) { error("Russian retry") }
        val empty = ParsedLabel(LabelBasis.PER_100_GRAMS, null, null, null, null)
        assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, 200.0, 10.0, 8.0, 22.0),
            retry(damaged + rows, clear + rows))
        for (bad in listOf("Per 100g", "Per 100g\nserving 50", "serving 50 Per 100g", "Per 100g serving 40")) {
            assertEquals(empty, retry(bad + rows, clear + rows))
        }
        assertEquals(empty, retry(damaged + rows, clear + rows.replace("10 5", "12 6")))
        assertEquals(empty, retry(damaged + rows, clear + rows.substringBefore("Fat")))
        assertEquals(empty, retry(damaged + rows, clear.replace(" g)", " ml)").replace("100g", "100ml") + rows))
        assertEquals(empty, retry(damaged.replace("50 д", "50 ml") + rows, clear + rows))
        assertEquals(empty, retry(damaged.replace("50 д", "50 mg") + rows, clear + rows))
        val conflict = damaged + rows + "\nFat 1 g\nFat 2 g"
        assertEquals(setOf(LabelField.FAT), retry(conflict, clear + rows).conflicts)
        assertNull(retry(conflict, clear + rows).calories)
        assertEquals(0.5, retry("Per 100g\nProtein 0.5 g", clear + rows).protein)
        assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, 200.0, 10.0, 8.0, 22.0), retry("Рег serving (50 g) Per 100g\nProtein (g) 5 10\nEnergy (kcal) 100 200\nFat (g) 4 8\nCarbs (g) 11 22",
            "Per serving (50 g) Per 100g\nProtein (g) 5 10\nEnergy (kcal) 100 200\nFat (g) 4 8\nCarbs (g) 11 22"))
        assertNull(LabelParser.confirmedServingRows(damaged, "Per 100g"))
        assertNull(LabelParser.confirmedServingRows(damaged, "mass 100g"))
        assertNull(LabelParser.confirmedServingRows("serving 50", clear))
    }

    @Test fun followsSharedUnitsAndBothPrintedEnergyPairs() {
        val result = parse("Энергетическая ценность, кДж (ккал) | 840 (200) | 420 (100)\n" +
            "Белки, г | 10 | 5\nЖиры (г) 3,2 1,6\nУглеводы, г 20 10\nиз них сахара, г 2 1")
        assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, 200.0, 10.0, 3.2, 20.0), result)
    }

    @Test fun readsSecondColumnAndAllowsPrintedRounding() {
        val label = LabelParser.parse("Per serving (250 ml) | Per 100 ml\n" +
            "Energy (kcal) 113 45\nProtein, g 1.3 0.5\nTotal fat (g) 0 0\nCarbohydrates, g 25 10")
        assertEquals(ParsedLabel(LabelBasis.PER_100_MILLILITERS, 45.0, 0.5, 0.0, 10.0), label)
    }

    @Test fun rejectsReversedAmountsAndNeverFillsFromTheServingAlone() {
        val result = parse("Энергия 100 ккал 200 ккал\nБелки 5 г 10 г\nЖиры, г 3 1,5\nУглеводы 7 г")
        assertEquals(ParsedLabel(LabelBasis.PER_100_GRAMS, null, null, 3.0, null,
            setOf(LabelField.CALORIES, LabelField.PROTEIN, LabelField.CARBS)), result)
        assertNull(parse("Белки, г 10 5\nБелки, г 10 5").protein)
        assertNull(parse("Белки, г 10 0,5").protein)
    }

    @Test fun neverInventsUnitsOrDecimalPlaces() {
        for (row in listOf("Белки 10 5", "Белки, мг 10 5", "Белки, г 10", "Белки, г 10 5 1",
            "Белки, г <10 5", "Белки, г 1 0 5", "Белки, г 10 | | 5", "Белки, г 10 5%",
            "Белки, г 10 5 на порцию")) assertNull(row, parse(row).protein)
        for (row in listOf("Энергия, кДж 840 420", "Энергия, кДж (ккал) 840 (200) 420 (10)",
            "Энергия, кДж (ккал) 200 (840) 100 (420)")) assertNull(row, parse(row).calories)
        for (title in listOf("На 100 г", "На 100 г | На порцию", "На 100 г | На порцию 50 мл",
            "На 100 г | На порцию 0 г", "На 100 г | На порцию 5О г")) {
            assertNull(title, LabelParser.parse("$title\nБелки, г 10 5").protein)
        }
    }
}
