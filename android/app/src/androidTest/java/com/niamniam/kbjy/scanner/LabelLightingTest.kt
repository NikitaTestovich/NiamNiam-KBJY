package com.niamniam.kbjy.scanner

import org.junit.Assert.*
import org.junit.Test

class LabelLightingTest {
    @Test fun evensOutShadowWithoutErasingDarkStrokes() {
        val width = 300
        val height = 120
        val pixels = IntArray(width * height) { i ->
            val x = i % width
            val light = 80 + x / 2
            val level = if (x % 30 < 3) light / 4 else light
            -0x1000000 or (level * 0x10101)
        }
        correctLighting(width, height,
            { y, row -> pixels.copyInto(row, 0, y * width, (y + 1) * width) },
            { y, row -> row.copyInto(pixels, y * width) })
        for (i in pixels.indices) {
            val value = pixels[i] and 255
            if (i % 30 < 3) assertTrue(value < 80) else assertTrue(value > 215)
            assertEquals(255, pixels[i] ushr 24)
        }
    }

    @Test fun tinyBlackImageStaysBlack() {
        correctLighting(1, 1, { _, row -> row[0] = -0x1000000 },
            { _, row -> assertEquals(-0x1000000, row[0]) })
    }
}
