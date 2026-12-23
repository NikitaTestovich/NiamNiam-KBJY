package com.niamniam.kbjy.scanner

import com.google.mlkit.vision.barcode.common.Barcode
import org.junit.Assert.assertEquals
import org.junit.Test

class CodeSelectionTest {
    @Test fun typedProductNumberNeedsTheRightLengthAndCheckDigit() {
        assertEquals(ean, typedProductCode(" 0797589001046 "))
        assertEquals(short, typedProductCode(short.value))
        assertEquals(upc, typedProductCode(upc.value))
        for (text in listOf("96385075", "400638133393", "", "00000000", "123", "https://example.org")) {
            assertEquals(null, typedProductCode(text))
        }
    }

    private val ean = DetectedCode(Barcode.FORMAT_EAN_13, "0797589001046")
    private val upc = DetectedCode(Barcode.FORMAT_UPC_A, "797589001046")
    private val short = DetectedCode(Barcode.FORMAT_EAN_8, "96385074")
    private val qr = DetectedCode(Barcode.FORMAT_QR_CODE, "https://example.org/promo")

    @Test fun productCodeWinsRegardlessOfDetectionOrder() {
        for (pair in listOf(listOf(qr, ean), listOf(ean, qr), listOf(qr, short), listOf(qr, upc))) {
            assertEquals(CodeSelection.Selected(pair.single { it != qr }), selectCode(pair))
        }
    }

    @Test fun twoProductsRequireChoiceButAliasesCountOnce() {
        assertEquals(CodeSelection.Choose(listOf(ean, short)), selectCode(listOf(ean, qr, upc, short, ean)))
        assertEquals(CodeSelection.Selected(upc), selectCode(listOf(upc, ean)))
    }

    @Test fun repeatedPassesNeverPromoteNumericQrOrHideASecondProduct() {
        val numericQr = qr.copy(value = short.value)
        val gs1 = DetectedCode(Barcode.FORMAT_DATA_MATRIX, "010079758900104621ABC")
        assertEquals(CodeSelection.Selected(ean), selectCode(listOf(numericQr, ean, gs1, upc, qr)))
        assertEquals(CodeSelection.Choose(listOf(upc, short)),
            selectCode(listOf(upc, numericQr, ean, gs1, short, qr, short)))
        assertEquals(CodeSelection.Selected(numericQr), selectCode(listOf(numericQr, numericQr)))
    }

    @Test fun qrTextCannotUseAnEanKeyOrPassALinkToTheDiary() {
        for (text in listOf(qr.value, "HTTPS://example.org/1", "текст с пробелами", "promo", ean.value)) {
            assertEquals(true, qr.copy(value = text).informationalQr)
        }
        assertEquals(false, qr.copy(value = "MY-LABEL-123").informationalQr)
        assertEquals(false, ean.informationalQr)
        assertEquals(true, qr.copy(value = ean.value).ambiguousQrNumber)
        assertEquals(false, ean.ambiguousQrNumber)
        assertEquals(false, qr.copy(value = "LABEL-01").ambiguousQrNumber)
        assertEquals(false, qr.copy(value = "123").ambiguousQrNumber)
    }

    @Test fun qrAndDataMatrixRemainOpaque() {
        val matrix = DetectedCode(Barcode.FORMAT_DATA_MATRIX, "010460123456789321ABC\u001d91xyz")
        for (code in listOf(qr, qr.copy(value = upc.value), matrix, qr.copy(value = "  text  "))) {
            assertEquals(CodeSelection.Selected(code), selectCode(listOf(code, code)))
            assertEquals(null, code.alternate)
        }
        assertEquals(CodeSelection.Choose(listOf(qr, matrix)), selectCode(listOf(qr, matrix)))
        assertEquals(ean.value, upc.alternate)
        assertEquals(upc.value, ean.alternate)
    }

    @Test fun rejectsEmptyAndDamagedProductCodes() {
        assertEquals(CodeSelection.Empty, selectCode(emptyList()))
        assertEquals(CodeSelection.Empty, selectCode(listOf(qr.copy(value = "  "), short.copy(value = "96385075"),
            upc.copy(value = "79758900104x"), ean.copy(value = "123"), ean.copy(value = "0000000000000"))))
        assertEquals(CodeSelection.Selected(qr), selectCode(listOf(short.copy(value = "12345678"), qr)))
    }
}
