package com.niamniam.kbjy.scanner

import org.junit.Assert.*
import org.junit.Test

class PerspectiveTest {
    @Test fun movesOnlyOneCornerAndRejectsFoldedOrTinyTables() {
        val full = TableQuad.Full
        val moved = full.move(0, .2, .15)
        assertEquals(TablePoint(.2, .15), moved.points.first())
        assertEquals(full.points.drop(1), moved.points.drop(1))
        assertEquals(full, full.move(0, .8, .8))
        assertEquals(full, full.move(0, .99, .0))
        assertEquals(full, full.move(2, -.4, .4))
        assertEquals(full, full.move(1, Double.NaN, .2))
    }

    @Test fun frameRoundTripPreservesPerspectiveAndAcceptsOlderSavedFrames() {
        val frame = LabelFrame(CropBox(.1, .2, .8, .95), 1, quad = TableQuad.Full.move(3, -.12, -.15))
        assertEquals(frame, LabelFrame.restore(frame.values()))
        assertNull(LabelFrame.restore(frame.values().take(6)).quad)
        assertNull(LabelFrame.restore(frame.values().take(5)).quad)
    }

    @Test fun convergingEdgesDoNotStretchWideOrTallTables() {
        val wide = TableQuad.Full.move(0, .1, 0.0).move(1, -.1, 0.0)
        assertEquals(2000 to 200, wide.outputSize(2000, 200))
        assertEquals(1400 to 519, wide.outputSize(1400, 500))
        val tall = TableQuad.Full.move(0, 0.0, .1).move(2, 0.0, -.1)
        assertEquals(200 to 2000, tall.outputSize(200, 2000))
    }

    @Test fun limitsRectifiedSizeForLargeSlantedPhotos() {
        val quad = TableQuad.Full.move(0, .0, .3).move(3, -.3, 0.0)
        val (w, h) = quad.outputSize(4096, 1536)
        assertTrue(w in 32..4096 && h in 32..4096 && w * h <= 6291456)
        assertEquals(800 to 600, TableQuad.Full.outputSize(800, 600))
    }
}
