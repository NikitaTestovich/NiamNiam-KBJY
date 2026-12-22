package com.niamniam.kbjy.scanner

import org.junit.Assert.*
import org.junit.Test

class CropGeometryTest {
    private val box = CropBox(.125, .25, .625, .75)

    @Test fun previewHasLetterboxMarginsAndClampsTouches() {
        assertThrows(IllegalArgumentException::class.java) { previewRect(0, 400, 4000, 2000) }
        val landscape = previewRect(320, 400, 4000, 2000)
        assertEquals(PreviewRect(0.0, 120.0, 320.0, 160.0), landscape)
        assertEquals(.25, landscape.fractionX(80.0), 0.0)
        assertEquals(0.0, landscape.fractionY(52.0), 0.0)
        assertEquals(1.0, landscape.fractionY(370.0), 0.0)
        val portrait = previewRect(360, 480, 1000, 2000)
        assertEquals(PreviewRect(60.0, 0.0, 240.0, 480.0), portrait)
        assertEquals(.5, portrait.fractionX(180.0), 0.0)
        assertEquals(.5, portrait.fractionY(240.0), 0.0)
    }

    @Test fun rotationPreservesTheSelectedSourceRegion() {
        var selection = box
        repeat(4) { turns ->
            assertEquals(PixelCrop(500, 500, 2500, 1500), selection.originalPixels(4000, 2000, 1, turns))
            selection = selection.clockwise()
        }
        assertEquals(box, selection)
    }

    @Test fun inverseExifIncludesBothDiagonalMirrorsAndManualRotation() {
        val corner = CropBox(0.0, 0.0, .25, .5)
        val expected = listOf(
            PixelCrop(0, 0, 100, 100), PixelCrop(300, 0, 400, 100),
            PixelCrop(300, 100, 400, 200), PixelCrop(0, 100, 100, 200),
            PixelCrop(0, 0, 200, 50), PixelCrop(0, 150, 200, 200),
            PixelCrop(200, 150, 400, 200), PixelCrop(200, 0, 400, 50),
        )
        expected.forEachIndexed { index, crop ->
            assertEquals(crop, corner.originalPixels(400, 200, index + 1, 0))
            assertEquals(crop, corner.clockwise().originalPixels(400, 200, index + 1, 1))
        }
        assertEquals(expected.first(), corner.originalPixels(400, 200, 0, 0))
    }

    @Test fun roundsOutwardsAndRejectsTinyCropsOrInvalidImages() {
        assertEquals(PixelCrop(12, 25, 64, 76), box.originalPixels(101, 101, 1, 0))
        assertEquals(PixelCrop(0, 0, 6000, 4000), CropBox.Full.originalPixels(6000, 4000, 1, 0))
        assertNull(box.originalPixels(400, 32, 1, 0))
        assertNull(box.originalPixels(32, 400, 1, 0))
        assertNull(box.originalPixels(0, 400, 1, 0))
        assertNull(box.originalPixels(400, 32769, 1, 0))
        assertThrows(IllegalArgumentException::class.java) { CropBox(.1, .1, .6, 1.1) }
        assertThrows(IllegalArgumentException::class.java) { CropBox(.1, -.1, .5, .6) }
        assertThrows(IllegalArgumentException::class.java) { CropBox(.1, .1, 1.2, .6) }
        assertThrows(IllegalArgumentException::class.java) { CropBox(-.1, .2, .5, .6) }
        assertThrows(IllegalArgumentException::class.java) { CropBox(0.0, .2, 1.0, .1) }
        assertThrows(IllegalArgumentException::class.java) { CropBox(.5, .1, .5, .5) }
        assertThrows(IllegalArgumentException::class.java) { CropBox(.1, .1, .5, Double.NaN) }
    }
}
