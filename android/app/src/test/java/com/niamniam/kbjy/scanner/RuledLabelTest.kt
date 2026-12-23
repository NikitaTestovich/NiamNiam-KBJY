package com.niamniam.kbjy.scanner

import org.junit.Assert.*
import org.junit.Test

class RuledLabelTest {
    private val width = 600
    private val height = 360

    private fun table(rows: List<Int>, columns: List<Int>, middleOnly: Boolean, tilt: Int = 0): ByteArray =
        ByteArray(width * height) { index ->
            val x = index % width
            val y = index / width - tilt * x / width
            val side = x in 8..590 && rows.any { y in it..it + 3 }
            val vertical = columns.any { x in it..it + 3 } &&
                (if (middleOnly) y in rows[1]..rows[2] else y in rows.first()..rows.last())
            if (side || vertical) 30 else 210.toByte()
        }

    @Test fun locatesThreeCellsBetweenHeadingAndEnergyDespiteSmallTilt() {
        val lines = listOf(12, 105, 235, 340)
        val grid = checkNotNull(ruledLabel(width, height, table(lines, listOf(10, 170, 335, 585), true, 6)))
        assertTrue(grid.horizontal)
        assertEquals(5, grid.cells.size)
        val middle = grid.cells[2]
        assertTrue(middle.left in 174..195 && middle.right in 311..335)
        assertTrue(middle.top in 110..135 && middle.bottom in 215..239)
        assertTrue(grid.cells.first().bottom < middle.top)
        assertTrue(grid.cells.last().top > middle.bottom)
        for (columns in listOf(listOf(10, 300, 585), listOf(10, 140, 280, 430, 585))) {
            assertNull(ruledLabel(width, height, table(lines, columns, true)))
        }
    }

    @Test fun keepsEachNameBesideExactlyOneColumnOfValues() {
        val rows = listOf(12, 66, 130, 195, 247, 301, 345)
        val grid = checkNotNull(ruledLabel(width, height, table(rows, listOf(10, 360, 584), false)))
        assertFalse(grid.horizontal)
        assertEquals(12, grid.cells.size)
        for ((key, value) in grid.cells.chunked(2)) {
            assertTrue(key.right < 360 && value.left > 363)
            assertTrue(key.top < value.bottom && value.top < key.bottom)
        }
        assertNull(ruledLabel(width, height, table(rows, listOf(10, 260, 440, 584), false)))
        assertNull(ruledLabel(width, height, table(rows, emptyList(), false)))
    }

    @Test fun refusesUnruledPartialAndUndersizedPhotographs() {
        assertNull(ruledLabel(200, 400, ByteArray(80000)))
        assertNull(ruledLabel(800, 200, ByteArray(160000)))
        assertNull(ruledLabel(width, height, ByteArray(width * height)))
        assertNull(ruledLabel(60, 36, ByteArray(2160)))
        assertNull(ruledLabel(width, height, table(listOf(10, 120, 330), listOf(400), false)))
        assertNull(ruledLabel(width, height, table(listOf(80, 120, 175, 220), listOf(200, 400), true)))
        assertNull(ruledLabel(width, height, table(listOf(10, 120, 175, 240), listOf(200, 400), true)))
        assertNull(ruledLabel(width, height, table(listOf(10, 105, 230, 345), listOf(200, 255), true)))
        assertNull(ruledLabel(width, height, table(listOf(10, 39, 230, 345), listOf(200, 355), true)))
    }

    @Test fun rejectsExtraColumnsAndCroppedEdgesOnStackedTables() {
        val rows = listOf(10, 65, 120, 180, 230, 280, 345)
        assertNull(ruledLabel(width, height, table(rows, listOf(190), false)))
        assertNull(ruledLabel(width, height, table(rows.take(5), listOf(350), false)))
        assertNull(ruledLabel(width, height, table(rows.drop(1), listOf(350), false)))
        assertNull(ruledLabel(width, height, table(rows.dropLast(1), listOf(350), false)))
        assertNull(ruledLabel(width, height, table((10..340 step 30).toList(), listOf(350), false)))
    }

    @Test fun nearbyMarksCannotCreateExtraCellsInsideOneThickDivider() {
        val rows = listOf(12, 105, 235, 340)
        val gray = table(rows, listOf(10, 170, 335, 585), true)
        for (x in 40..550) {
            gray[88 * width + x] = 10
            gray[254 * width + x] = 10
        }
        val result = checkNotNull(ruledLabel(width, height, gray))
        assertTrue(result.horizontal)
        assertEquals(5, result.cells.size)
    }
}
