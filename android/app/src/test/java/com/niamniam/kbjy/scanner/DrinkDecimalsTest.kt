package com.niamniam.kbjy.scanner

import org.junit.Assert.*
import org.junit.Test

class DrinkDecimalsTest {
    private val label = ParsedLabel(LabelBasis.PER_100_MILLILITERS, 60.0, null, null, null)
    private val fat = "Ttuszcz 32g 80g 11%"
    private val retry = "Ttuszz 32g 80g 11%"
    private fun words(line: String, y: Int = 0) = line.split(' ').mapIndexed { i, text ->
        TableLine(text, i * 70, y, i * 70 + 50, y + 40)
    }

    @Test fun requiresBothColumnsAndAllowsPrintedRoundingButNeverImportsPercentOrSugar() {
        val cells = words(fat) + words("_ Weglowodany 479 129 5%", 60) +
            words("w tym cukry 47g 12g 13%", 120) + words("‘Biatko — 309 759 15%", 180)
        val repeated = "$retry\nWęglowodany 47q 129 5%\nw tym cukry 47g 12g 13%\nBiałko 30g 7,59 15%"
        val seen = mutableListOf<Int>()
        val readings = mapOf("32g" to "3,2g", "80g" to "8,0g", "479" to "4.7 g",
            "129" to "12g", "309" to "3,0g", "759" to "7,5g")
        val result = label.confirmDrinkDecimals(250, cells, repeated) { word, h ->
            seen += h
            readings.getValue(word.text)
        }
        assertEquals(label.copy(fat = 3.2, carbs = 4.7, protein = 3.0), result)
        assertEquals(List(6) { listOf(84, 112) }.flatten(), seen)
    }

    @Test fun ambiguousOrInconsistentCellsStayBlank() {
        fun reject(original: String = fat, repeated: String = retry, volume: Int = 250,
                   first: String = "3,2g", second: String = "8,0g", changeAt: Int = -1) {
            val result = label.confirmDrinkDecimals(volume, words(original), repeated) { word, height ->
                if (height == 112 && changeAt == word.left) "9,9g" else if (word.left == 70) first else second
            }
            assertEquals(label, result)
        }
        for (invalid in listOf("32g", "3,29", "3,2%", "<3,2g", "3.2 mg", "3,20g")) reject(first = invalid)
        reject(second = "8,09")
        reject(original = "Tłuszcz 32g 0g 11%", repeated = "Tłuszcz 32g 0g 11%", second = "0g")
        reject(changeAt = 70)
        reject(changeAt = 140)
        reject(volume = 200)
        reject(volume = 0)
        reject(original = fat.replace("32", "23"))
        reject(repeated = retry.replace("80", "8,8"))
        reject(repeated = retry.replace("11%", "17%"))
        reject(repeated = "$retry\n$retry")
        reject(repeated = "Tłuszcz 32g 80g")
        reject(repeated = "Tłuszcz 32g 80g 11g")
        reject(original = "Tłuszcz 32g 80g")
        reject(original = "Tłuszcz 32g 80g 11g")
        reject(original = "Tłuszcz 80g 32g 11%")
        reject(original = "Tłuszcz 00g 00g 0%", repeated = "Tłuszcz 00g 00g 0%", first = "0,0g", second = "0,0g")
    }

    @Test fun noRetryWhenAnchorsOrGeometryAreUnsafe() {
        fun skip(original: ParsedLabel = label, cells: List<TableLine> = words(fat)) {
            assertEquals(original, original.confirmDrinkDecimals(250, cells, retry) { _, _ -> error("unexpected crop") })
        }
        skip(label.copy(basis = LabelBasis.PER_100_GRAMS))
        skip(label.copy(calories = null))
        skip(label.copy(conflicts = setOf(LabelField.FAT)))
        skip(label.copy(fat = 3.2))
        skip(label.copy(protein = 3.0))
        skip(label.copy(carbs = 4.7))
        skip(cells = words(fat) + words(fat, 50))
        skip(cells = words("w tym cukry 32g 80g 11%"))
        skip(cells = words(fat).map { if (it.left == 70) it.copy(right = 140) else it })
        skip(cells = words(fat).map { if (it.left == 70) it.copy(top = 80, bottom = 120) else it })
        skip(cells = words("32g Ttuszcz 80g 11%"))
    }
}
