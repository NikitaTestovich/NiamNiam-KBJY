package com.niamniam.kbjy

import com.niamniam.kbjy.data.FoodSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FoodSourceLabelTest {
    @Test fun personalAndLegacyCardsUseOnlyTheirStoredSource() {
        val expected = mapOf(
            FoodSource.LOCAL_RECIPE to ("Мой рецепт" to "My recipe"),
            FoodSource.LOCAL_LABEL to ("По этикетке" to "From label"),
            FoodSource.LOCAL_MANUAL to ("Мой продукт" to "My product"),
            FoodSource.LEGACY_UNKNOWN to ("Не указан" to "Not specified"),
            FoodSource.PRODUCER_LABEL to ("Этикетка производителя" to "Manufacturer label"),
            FoodSource.SHARED_CATALOG to ("Общий каталог" to "Shared catalog"),
        )
        expected.forEach { (source, names) ->
            assertEquals(names.first, source.label(false))
            assertEquals(names.second, source.label(true))
        }
    }

    @Test fun everyStoredSourceHasADistinctReadableLabelInBothLanguages() {
        for (english in listOf(false, true)) {
            val names = FoodSource.entries.map { it.label(english) }
            assertEquals(FoodSource.entries.size, names.distinct().size)
            assertTrue(names.all { it.isNotBlank() && '_' !in it })
        }
    }
}
