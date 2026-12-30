package com.niamniam.kbjy.scanner

import org.junit.Assert.*
import org.junit.Test

class LiveReadingTest {
    private val a = typedProductCode("4600605033906")!!
    private val b = typedProductCode("96385074")!!

    @Test fun requiresThreeRecentMatchesAndStopsAfterDelivery() {
        val gate = LiveReading()
        val hit = CodeSelection.Selected(a)
        assertNull(gate.next(hit, 0))
        assertNull(gate.next(hit, 100))
        assertNull(gate.next(CodeSelection.Empty, 200))
        assertNull(gate.next(hit, 300))
        assertNull(gate.next(hit, 3000))
        assertNull(gate.next(hit, 3200))
        assertEquals(hit, gate.next(hit, 3400))
        assertNull(gate.next(hit, 3500))
    }

    @Test fun aChangingProductResetsButOrderDoesNotMatter() {
        val gate = LiveReading()
        assertNull(gate.next(CodeSelection.Selected(a), 0))
        assertNull(gate.next(CodeSelection.Selected(b), 100))
        val pair = CodeSelection.Choose(listOf(a, b))
        assertNull(gate.next(pair, 200))
        assertNull(gate.next(CodeSelection.Choose(listOf(b, a)), 300))
        assertEquals(pair, gate.next(pair, 400))
    }
}
