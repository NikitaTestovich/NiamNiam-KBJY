package com.niamniam.kbjy.scanner

import com.google.mlkit.vision.barcode.common.Barcode
import com.niamniam.kbjy.data.StarterCatalog

internal data class DetectedCode(val format: Int, val value: String) {
    private val gtinLength get() = when (format) {
        Barcode.FORMAT_EAN_8 -> 8
        Barcode.FORMAT_UPC_A -> 12
        Barcode.FORMAT_EAN_13 -> 13
        else -> null
    }
    val product get() = gtinLength != null
    val alternate get() = if (product) StarterCatalog.alternateBarcode(value) else null

    fun usable(): Boolean {
        val length = gtinLength ?: return value.isNotBlank()
        if (value.length != length || value.any { it !in '0'..'9' } || value.all { it == '0' }) return false
        // From the check digit to the left, weights alternate between 1 and 3.
        return value.reversed().withIndex().sumOf { (index, digit) ->
            digit.digitToInt() * if (index % 2 == 0) 1 else 3
        } % 10 == 0
    }
}

internal sealed interface CodeSelection {
    data object Empty : CodeSelection
    data class Selected(val code: DetectedCode) : CodeSelection
    data class Choose(val options: List<DetectedCode>) : CodeSelection
}

internal fun selectCode(candidates: List<DetectedCode>): CodeSelection {
    val valid = candidates.filter { it.usable() }
    val products = valid.filter { it.product }
    val options = if (products.isEmpty()) valid.distinctBy { it.value }
        else products.distinctBy { if (it.format == Barcode.FORMAT_UPC_A) "0" + it.value else it.value }
    return when (options.size) {
        0 -> CodeSelection.Empty
        1 -> CodeSelection.Selected(options.single())
        else -> CodeSelection.Choose(options)
    }
}
