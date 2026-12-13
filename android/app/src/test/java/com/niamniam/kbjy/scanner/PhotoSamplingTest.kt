package com.niamniam.kbjy.scanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhotoSamplingTest {
    @Test fun preservesDetailWithinBudget() {
        assertEquals(1, photoSampleSize(3072, 2048))
        assertEquals(1, photoSampleSize(4096, 1024))
        assertEquals(1, photoSampleSize(800, 800))
    }

    @Test fun boundsMemoryBeforeDecodingInEitherOrientation() {
        assertEquals(2, photoSampleSize(3073, 2048))
        assertEquals(2, photoSampleSize(4000, 3000))
        assertEquals(4, photoSampleSize(6000, 8000))
        assertEquals(2, photoSampleSize(4097, 300))
        assertEquals(2, photoSampleSize(300, 4097))
        assertEquals(4, photoSampleSize(6145, 4096))
    }

    @Test fun rejectsInvalidAndImplausibleDimensions() {
        assertNull(photoSampleSize(-1, 200))
        assertNull(photoSampleSize(200, 0))
        assertNull(photoSampleSize(Int.MAX_VALUE, Int.MAX_VALUE))
        assertNull(photoSampleSize(1, Int.MAX_VALUE))
    }
}
