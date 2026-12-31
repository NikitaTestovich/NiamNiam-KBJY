package com.niamniam.kbjy

import com.niamniam.kbjy.scanner.validCatalogBarcode

internal const val MAX_PROPOSAL_CODES = 8

internal fun proposalCodes(links: List<String>): List<String> =
    links.filter(::validCatalogBarcode).distinctBy { it.padStart(14, '0') }

internal fun validateProposalCodes(selected: List<String>, recipe: Boolean) {
    require(!recipe || selected.isEmpty())
    require(selected.size <= MAX_PROPOSAL_CODES && proposalCodes(selected) == selected)
}
