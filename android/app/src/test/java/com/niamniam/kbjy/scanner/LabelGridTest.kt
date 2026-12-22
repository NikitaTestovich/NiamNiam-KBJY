package com.niamniam.kbjy.scanner

import org.junit.Assert.*
import org.junit.Test

class LabelGridTest {
    private fun grid(extra: Boolean = false, incomplete: Boolean = false): ByteArray {
        val xRules = listOf(10, 290, 586) + if (extra) listOf(440) else emptyList()
        val yRules = if (incomplete) listOf(10, 70, 110) else listOf(10, 70, 110, 150, 190)
        return ByteArray(600 * 270) { index ->
            val x = index % 600
            val y = index / 600
            if (xRules.any { x in it..it+3 } || yRules.any { y in it..it+3 }) 80 else 8
        }
    }

    @Test fun keepsTheLabelAndItsValueOnTheSameRowAndExcludesRules() {
        val table = checkNotNull(lightGrid(600, 270, grid()))
        assertEquals(5, table.rows.size)
        assertTrue(table.rows[0].first > 13 && table.rows[0].last < 70)
        assertTrue(table.rows[3].first > 153 && table.rows[3].last < 190)
        assertTrue(table.rows[4].first > 193)
        assertTrue(table.names.first > 13 && table.names.last < 290)
        assertTrue(table.values.first > 293 && table.values.last < 586)
    }

    @Test fun neverCombinesTwoNumericColumnsOrUnrelatedText() {
        assertNull(lightGrid(600, 270, grid(extra = true)))
        assertNull(lightGrid(600, 270, grid(incomplete = true)))
        assertNull(lightGrid(600, 270, ByteArray(600 * 270)))
        assertNull(lightGrid(320, 420, ByteArray(320 * 420)))
        assertNull(lightGrid(320, 52, ByteArray(320 * 52)))
    }
}
