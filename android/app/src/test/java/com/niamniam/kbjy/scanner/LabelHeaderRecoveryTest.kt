package com.niamniam.kbjy.scanner

import org.junit.Assert.*
import org.junit.Test

class LabelHeaderRecoveryTest {
    @Test fun drinkColumnsRequireMatchingVolumesEnergyAndUnits() {
        val label = "Wartość w porcji % RWS*\nodżywcza w 100 ml 250 ml w porcji 250 ml\n" +
            "produktu: produktu produktu produktu\nWartość 249 kJ 628 kJ\nenergetyczna 60 kcal 150 kcal 8%"
        val noisy = "Wartos¢ W рог % RWS*\nodzywaa w100ml 250ml wporci 250 ml\n" +
            "produktu: produktu produktu produktu\nWartos¢ 249k} 628K)\nenergetyczna 60 kcal 150 kcal 8%"
        val expected = ParsedLabel(LabelBasis.PER_100_MILLILITERS, 60.0, null, null, null)
        assertEquals(250, drinkServingVolume(noisy))
        assertNull(drinkServingVolume("Milk 250 ml 8% RWS"))
        assertEquals(expected, recoverLabelHeader(noisy, label) { pass ->
            assertEquals(HeaderPass.ENGLISH_BLOCK, pass)
            label
        })
        val reduced = noisy.replace("W рог", "\\ porci").replace("wporci", "м рог!")
        assertEquals(expected, recoverLabelHeader(noisy, reduced) { label })
        assertNull(recoverLabelHeader(noisy, reduced) { reduced })
        assertNull(recoverLabelHeader(noisy, reduced.replace("250 ml", "200 ml")) { label })
        assertNull(recoverLabelHeader(noisy, reduced + "\nNährwerte pro 100 g") { label })
        for (bad in listOf(label.replace("100 ml", "100 g"), label.replace("250 ml", "200 ml"),
            label.replace("250 ml", "0 ml"), label.replace("porcji 250", "porcji 200"),
            label.substringAfter("produktu\n") + "\n" + label.substringBefore("produktu\n"),
            label.replace("60 kcal", "60 kJ"),
            label.replace("150 kcal", "15 kcal"), label.replace("628", "128"),
            label.replace("60 kcal 150 kcal", "150 kcal 60 kcal"), label.replace("8%", "8 g"),
            label.replace("60 kcal", "kcal"), label + "\nper serving", label + "\n90 kcal")) {
            assertNull(bad, recoverLabelHeader(noisy, noisy) { bad })
        }
        assertNull(recoverLabelHeader(label, label.replace("60 kcal", "50 kcal")) { label })
        assertNull(recoverLabelHeader("250 ml 100 ml 60 kcal", "") { error("unexpected retry") })
    }
    private val grams = ParsedLabel(LabelBasis.PER_100_GRAMS, null, null, null, null)
    private fun noRetry(mode: HeaderPass): String = error("Unexpected $mode retry")

    @Test fun neverGuessesFromNetWeightLactosePricingOrBrokenUnits() {
        for (text in listOf("Цена 100 г", "Milk 100 ml", "Масса нетто 100 г продукта: белки 5 г",
                "Lactose < 0.1 g/100g", "124g de viande pour 100g de produit fini",
                "NUTRITIONAL INFORMATION\nWARTOSC ODZYWCZA NA 100 6",
                "Valeurs nutritionnelles\npoids net 100 g", "Пищевая ценность 1007\nБелки 10 г",
                "Пищевая ценность 100 г на порцию", "на 100 г\nна 100 мл")) {
            assertNull(text, recoverLabelHeader(text, text) { "" })
        }
    }

    @Test fun acceptsOnlyThePrintedBasisAndKeepsValuesInOtherColumnsOut() {
        for (text in listOf("значения) 100 гпродукта: белки - 5,5 мы -4.3 Г,",
                "Valeurs nutritionnelles moyennes pour : 100g de produit",
                "Valeurs nutritionnelles | Pour | Portion\nmoyennes 100g | 75g\n128 kcal | 96 kcal",
                "Durchschnittliche Nahrwerte pro 100g/ Average nutritional values per /",
                "WARTOSC ODZYWCZA NA 100 G\nProtein 11 g")) {
            assertEquals(text, grams, recoverLabelHeader(text, text, ::noRetry))
        }
        val drink = "Nährwerte pro 100 ml"
        assertEquals(grams.copy(basis = LabelBasis.PER_100_MILLILITERS), recoverLabelHeader(drink, drink, ::noRetry))
        val juice = "Средние значения) 100 мл продукта: углеводы 7 г"
        assertEquals(grams.copy(basis = LabelBasis.PER_100_MILLILITERS), recoverLabelHeader(juice, juice, ::noRetry))
        assertNull(recoverLabelHeader(drink, "Nahrwerte pro 100g", ::noRetry))
        assertNull(recoverLabelHeader("Масса нетто 100 г", "", ::noRetry))
    }

    @Test fun sparseRussianHeaderNeverImportsDamagedMacrosOrAServing() {
        val raw = "ПИЩЕВАЯ ЦЕННОСТЬ 100, од\nБЕЛКИ В\n(калорийность) 1628 ккал"
        fun retry(value: String) = recoverLabelHeader(raw, raw) {
            assertEquals(HeaderPass.RUSSIAN_SPARSE, it)
            value
        }
        assertEquals(grams, retry("Пищевая ценность 100 г Про Дук\nБЕЛКИ 710г"))
        assertNull(retry("на порцию 50 г"))
        assertNull(retry("на 100 мл на порцию"))
        assertNull(retry("на 100 г\nна 100 мл"))
        assertNull(retry("Пищевая ценность на порцию"))
        assertNull(retry("Пищевая ценность на 100 г на 100 мл"))
        assertEquals(grams.copy(basis = LabelBasis.PER_100_MILLILITERS), retry("Пищевая ценность 100 мл"))
        assertNull(retry("Масса нетто 100 г"))
    }

    @Test fun repeatsOnlyExplicitCaloriesOnASingleBasisWithMatchingUnits() {
        val raw = "Durchschnittliche Nahrwerte\nрго 1009\nBrennwert 604 kd / 144 kcal"
        val retry = "Nahrwerte r\npro 100g\nBrennwert 604 kd / 144 kcal"
        fun recover(value: String) = recoverLabelHeader(raw, raw) {
            assertEquals(HeaderPass.ENGLISH_BLOCK, it)
            value
        }
        assertEquals(grams.copy(calories = 144.0), recover(retry))
        assertEquals(grams, recover(retry.replace("144", "14,4")))
        assertEquals(grams, recover("$retry\nportion 20 g 29 kcal"))
        assertEquals(grams, recover(retry.replace("kcal", "kJ")))
        assertNull(recover("Nahrwerte pro 1009"))
        assertNull(recover("$retry\nper serving"))
        val zero = retry.replace("144", "0")
        assertEquals(grams, recoverLabelHeader(raw.replace("144", "0"), raw.replace("144", "0")) { zero })
        val drained = "POUR 1006 DE PRODUIT EGOUTT\nEnergie | 462 К/-109 kcal"
        assertEquals(grams.copy(calories = 109.0),
            recoverLabelHeader(drained, drained) { "POUR 100G DE PRODUIT EGOUTT\n462 kJ-109 kcal" })
    }

    @Test fun retriesMissingRowOnlyUnderNutritionHeading() {
        val french = "Valeurs nutritionnelles\nEnergie\nPar tranche de 40g 50 kcal"
        assertEquals(grams, recoverLabelHeader(french, french) {
            assertEquals(HeaderPass.ENGLISH_AUTO, it)
            "Valeurs nutritionnelles\nEnergie\nPour 100g 124kcal\nPar tranche de 40g 50 kcal"
        })
        assertNull(recoverLabelHeader(french, french) { "Pour 100g de sauce, ajouter du sel" })
    }
}
