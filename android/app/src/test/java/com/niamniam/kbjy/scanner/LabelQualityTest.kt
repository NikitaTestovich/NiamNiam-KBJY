package com.niamniam.kbjy.scanner

import org.junit.Assert.*
import org.junit.Test

class LabelQualityTest {
    private fun inspect(level: (Int, Int) -> Int) = labelQuality(320, 160) { y, row ->
        for (x in row.indices) row[x] = level(x, y) * 0x010101 or (0xff shl 24)
    }

    @Test fun distinguishesClippedLightAndShadowFromFaintEdges() {
        assertEquals(PhotoWarning.GLARE, inspect { x, _ -> 247 + x % 9 })
        assertEquals(PhotoWarning.DARK, inspect { _, y -> y % 30 })
        assertEquals(PhotoWarning.SOFT, inspect { x, _ -> 120 + x % 10 })
        assertEquals(PhotoWarning.SOFT, inspect { x, _ -> 50 + kotlin.math.abs(x % 60 - 30) * 6 })
    }

    @Test fun textOnLightOrInvertedBackgroundAndThinHorizontalLinesStayReadable() {
        assertNull(inspect { x, _ -> if (x % 60 == 0) 4 else 255 })
        assertNull(inspect { _, y -> if (y % 50 == 0) 252 else 0 })
        assertNull(inspect { x, y -> if (x % 16 < 5 && y % 24 > 7) 48 else 160 })
    }

    @Test fun tinyImagesDoNotProvideEnoughEvidence() {
        assertNull(labelQuality(12, 100) { _, _ -> fail() })
        assertNull(labelQuality(300, 10) { _, _ -> fail() })
    }
}
