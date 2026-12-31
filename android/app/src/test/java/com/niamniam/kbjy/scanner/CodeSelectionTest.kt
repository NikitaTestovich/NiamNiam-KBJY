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

    @Test fun ordinaryQrAndDataMatrixRemainOpaque() {
        val matrix = DetectedCode(Barcode.FORMAT_DATA_MATRIX, "warehouse-ABC")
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
    private fun matrix(text: String) = DetectedCode(Barcode.FORMAT_DATA_MATRIX, text)

    @Test fun digitalLinkKeepsOnlyTheProductAcrossQualifiers() {
        val base = "HTTPS://example.org/items/01/00797589001046"
        for (suffix in listOf("", "/10/LOT", "/22/A/10/LOT/21/XYZ", "/235/serial%2Fpart")) {
            assertEquals(CodeSelection.Selected(ean), selectCode(listOf(matrix(base + suffix))))
        }
        for (suffix in listOf("/21", "/10/", "/21/first/21/second", "/10//21/serial")) {
            val link = base + suffix
            assertEquals(link, CodeSelection.Empty, selectCode(listOf(matrix(link))))
            val promo = qr.copy(value = link)
            assertEquals(CodeSelection.Selected(promo), selectCode(listOf(promo)))
            assertEquals(true, promo.informationalQr)
        }
    }

    @Test fun invalidHostAndMissingOrMalformedPrimaryKeyCannotIdentifyAProduct() {
        for (link in listOf("https:///01/00797589001046", "https://example.org/01",
            "https://example.org/01/797589001046", "https://example.org/01/0079758900104X",
            "https://example.org/01/14600605033904")) {
            assertEquals(link, CodeSelection.Empty, selectCode(listOf(matrix(link))))
        }
    }

    @Test fun incompleteAndConflictingDataMatrixFieldsCannotOverridePrintedNumber() {
        val primary = "0100797589001046"
        for (text in listOf("]d221serial", "01", primary + "21", primary + "/1abc",
            primary + "21abc\u001d0100000096385074")) {
            assertEquals(text, CodeSelection.Empty, selectCode(listOf(matrix(text))))
            assertEquals(CodeSelection.Selected(short), selectCode(listOf(matrix(text), short)))
        }
    }

    @Test fun personalQrWithUnderscoreIsNotANumericBarcode() {
        val label = qr.copy(value = "BOX_1234")
        assertEquals(false, label.ambiguousQrNumber)
        assertEquals(false, label.informationalQr)
        assertEquals(false, qr.copy(value = "9638/074").ambiguousQrNumber)
        assertEquals(null, typedProductCode("9638/074"))
    }

    @Test fun markingDropsSerialAndMatchesPrintedCode() {
        for (prefix in listOf("", "]d2", "\u001d")) {
            val mark = matrix(prefix + "010079758900104621ABC\u001d91xyz")
            assertEquals(CodeSelection.Selected(ean), selectCode(listOf(qr, mark)))
            assertEquals(CodeSelection.Selected(upc), selectCode(listOf(mark, upc)))
        }
        assertEquals(CodeSelection.Selected(short), selectCode(listOf(matrix("0100000096385074"))))
        val pack = selectCode(listOf(matrix("011460060503390321A"))) as CodeSelection.Selected
        assertEquals("14600605033903", pack.code.value)
        assertEquals(true, pack.code.product)
        assertEquals(null, pack.code.alternate)
    }

    @Test fun digitalLinkAndDifferentPrintedCodeRequireChoice() {
        val link = qr.copy(value = "https://id.gs1.org/01/04600605033906/21/abc?17=271201")
        val item = typedProductCode("4600605033906")!!
        assertEquals(CodeSelection.Selected(item), selectCode(listOf(link, qr)))
        assertEquals(CodeSelection.Choose(listOf(ean, item)), selectCode(listOf(link, ean)))
        assertEquals(CodeSelection.Selected(item), selectCode(listOf(matrix(link.value), item)))
    }

    @Test fun rejectsBrokenMarksAndNeverExtractsPromoParameters() {
        for (bad in listOf("0104600605033907", "0100000000000000", "0104600605033906oops", "01046006050339060104600605033906")) {
            assertEquals(CodeSelection.Empty, selectCode(listOf(matrix(bad))))
        }
        for (url in listOf("https://example.org/?01=04600605033906", "https://example.org/01/04600605033907",
            "https://example.org/01/04600605033906/01/00797589001046", "https://a@b.org/01/04600605033906",
            "https://example.org/01/04600605033906/promo", "https://bad host/01/04600605033906")) {
            assertEquals(CodeSelection.Selected(ean), selectCode(listOf(qr.copy(value = url), ean)))
        }
    }
}
