package com.mena97villalobos.scanner.encoding.qrcode

import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.parseRowHex
import com.mena97villalobos.scanner.testing.toRowHex
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The encoder reproduces the ZXing-verified goldens module for module on every platform (the
 * same test runs on the JVM and on the iOS simulator).
 */
class QrGoldenTest {

    @Test
    fun smallSymbolsMatchTheirGoldens() {
        assertEquals(qrGoldenCases.map { it.name }.toSet(), QrGoldens.symbols.keys)
        for (case in qrGoldenCases) {
            val (width, rows) = QrGoldens.symbols.getValue(case.name)
            val matrix = case.encode().assertSuccess(case.name)
            assertEquals(width, matrix.width, "${case.name} width")
            assertEquals(rows, matrix.toRowHex(), "${case.name} modules")
            assertEquals(parseRowHex(rows, width, BarcodeFormat.QR_CODE, matrix.encodedContents), matrix, case.name)
        }
    }

    @Test
    fun largeSymbolsMatchTheirDigests() {
        assertEquals(qrDigestCases.map { it.name }.toSet(), QrGoldens.digests.keys)
        for (case in qrDigestCases) {
            val (width, digest) = QrGoldens.digests.getValue(case.name)
            val matrix = case.encode().assertSuccess(case.name)
            assertEquals(width, matrix.width, "${case.name} width")
            assertEquals(digest, matrix.moduleDigest(), "${case.name} modules")
        }
    }
}
