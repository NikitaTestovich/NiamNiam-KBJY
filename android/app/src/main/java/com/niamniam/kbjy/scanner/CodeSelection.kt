package com.niamniam.kbjy.scanner

import com.google.mlkit.vision.barcode.common.Barcode
import com.niamniam.kbjy.data.StarterCatalog
import java.net.URI
import java.net.URISyntaxException

// Internal format for a validated packaging GTIN with a non-zero indicator.
private const val GTIN_14 = -14
private val identifier = Regex("[0-9]{14}")
private val qualifier = setOf("10", "21", "22", "235")

private fun digitalLink(text: String): String? {
    val uri = try { URI(text) } catch (_: URISyntaxException) { return null }
    if (!uri.scheme.equals("https", true) || uri.host == null || uri.rawUserInfo != null) return null
    val parts = uri.rawPath.removePrefix("/").split('/')
    val key = parts.indexOf("01")
    if (key < 0 || key + 1 >= parts.size) return null
    val seen = mutableSetOf<String>()
    var i = key + 2
    while (i < parts.size) {
        val name = parts[i]
        if (name !in qualifier || !seen.add(name) || parts.getOrNull(i + 1).isNullOrEmpty()) return null
        i += 2
    }
    return parts[key + 1]
}

private fun gtin(value: String): DetectedCode? {
    if (!identifier.matches(value)) return null
    return when {
        value.startsWith("000000") -> typedProductCode(value.takeLast(8))
        value.startsWith('0') -> typedProductCode(value.drop(1))
        else -> DetectedCode(GTIN_14, value).takeIf { it.usable() }
    }
}

// Extract only the primary identifier. Never use a batch, serial or signature as a product key.
private fun DetectedCode.selectionKey(): DetectedCode? {
    if (format != Barcode.FORMAT_QR_CODE && format != Barcode.FORMAT_DATA_MATRIX) return this
    if (value.startsWith("https://", ignoreCase = true)) {
        val number = digitalLink(value)
        return number?.let(::gtin) ?: if (format == Barcode.FORMAT_QR_CODE) this else null
    }
    if (format != Barcode.FORMAT_DATA_MATRIX) return this
    val data = value.removePrefix("]d2").removePrefix("\u001d")
    if (!data.startsWith("01")) return if (data == value) this else null
    if (data.length < 16) return null
    val tail = data.drop(16).removePrefix("\u001d")
    if (tail.isNotEmpty() && (tail.length < 3 || tail.take(2) == "01" || tail.take(2).any { it !in '0'..'9' })) return null
    if ("\u001d01" in tail) return null
    return gtin(data.substring(2, 16))
}

internal fun validCatalogBarcode(value: String): Boolean =
    if (value.length == 14) DetectedCode(GTIN_14, value).usable()
    else typedProductCode(value)?.value == value

internal fun typedProductCode(input: String): DetectedCode? {
    val value = input.trim()
    val format = when (value.length) {
        8 -> Barcode.FORMAT_EAN_8
        12 -> Barcode.FORMAT_UPC_A
        13 -> Barcode.FORMAT_EAN_13
        else -> return null
    }
    return DetectedCode(format, value).takeIf { it.usable() }
}

internal data class DetectedCode(val format: Int, val value: String) {
    private val gtinLength get() = when (format) {
        GTIN_14 -> 14
        Barcode.FORMAT_EAN_8 -> 8
        Barcode.FORMAT_UPC_A -> 12
        Barcode.FORMAT_EAN_13 -> 13
        else -> null
    }
    val product get() = gtinLength != null
    val alternate get() = if (product) StarterCatalog.alternateBarcode(value) else null

    // QR text shares a storage key with EAN/UPC. A QR that looks like a GTIN
    // must not open a product stored under that number.
    val ambiguousQrNumber get() = format == Barcode.FORMAT_QR_CODE &&
        value.length in setOf(8, 12, 13, 14) && value.all { it in '0'..'9' }

    // Preserve exact legacy matches. Only identifier-like QR labels can start
    // a new manual entry. A promotion or sentence cannot become its barcode.
    val informationalQr get() = format == Barcode.FORMAT_QR_CODE &&
        (value.any { !it.isLetterOrDigit() && it != '-' && it != '_' } ||
            value.none { it.isDigit() } || value.all { it.isDigit() })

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
    // Keep the printed EAN/UPC as the preferred spelling of an equivalent number.
    val valid = candidates.sortedByDescending { it.product }.mapNotNull { it.selectionKey() }.filter { it.usable() }
    val products = valid.filter { it.product }
    val options = if (products.isEmpty()) valid.distinctBy { it.value }
        else products.distinctBy { if (it.format == Barcode.FORMAT_UPC_A) "0" + it.value else it.value }
    return when (options.size) {
        0 -> CodeSelection.Empty
        1 -> CodeSelection.Selected(options.single())
        else -> CodeSelection.Choose(options)
    }
}
