package com.niamniam.kbjy

import org.junit.Assert.*
import org.junit.Test

class ProposalCodesTest {
    @Test fun onlyDistinctProductNumbersAreOffered() {
        val valid = listOf("0797589001046", "96385074", "10012345000017")
        val invalid = listOf("https://example.org", "010460123456789321ABC", "96385075", "00000000", " 96385074")
        assertEquals(valid, proposalCodes(valid + invalid + "797589001046"))
        validateProposalCodes(valid, false)
        validateProposalCodes(emptyList(), true)
        for (code in invalid) {
            assertThrows(IllegalArgumentException::class.java) { validateProposalCodes(listOf(code), false) }
        }
        assertThrows(IllegalArgumentException::class.java) { validateProposalCodes(valid, true) }
        assertThrows(IllegalArgumentException::class.java) { validateProposalCodes(valid + "797589001046", false) }
    }

    @Test fun limitsConfirmedNumbersToEight() {
        val codes = (1..9).map { "100000$it" + ((10 - (3 + it * 3) % 10) % 10) }
        validateProposalCodes(codes.take(8), false)
        assertThrows(IllegalArgumentException::class.java) { validateProposalCodes(codes, false) }
    }
}
