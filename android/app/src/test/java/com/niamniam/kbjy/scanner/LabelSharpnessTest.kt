package com.niamniam.kbjy.scanner

import org.junit.Assert.*
import org.junit.Test

class LabelSharpnessTest {
    private fun score(gray: (Int, Int) -> Int) = labelSharpness(IntArray(96 * 72) {
        gray(it % 96, it / 96) * 0x010101
    }, 96, 72)

    @Test fun sharpStrokesBeatDefocusedStrokes() {
        fun stroke(x: Int) = if (x % 12 < 4) 20 else 230
        val sharp = score { x, _ -> stroke(x) }
        val soft = score { x, _ -> (0..4).sumOf { stroke(x + it) } / 5 }
        assertTrue(sharp > soft && soft > 0)
    }

    @Test fun ignoresPeripheralDetailAndSmallNoise() {
        assertEquals(0.0, score { x, y ->
            if (x < 10 || y > 65) 255 * (x % 2) else 120 + (x + y) % 4
        }, 0.0)
    }
}
