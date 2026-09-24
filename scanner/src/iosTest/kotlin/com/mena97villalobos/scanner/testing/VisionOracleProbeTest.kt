package com.mena97villalobos.scanner.testing

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Probes whether Apple Vision can serve as an oracle in this test process.
 *
 * On a booted simulator (`-Pscanner.iosSimulator=<UDID>`, which sets `SCANNER_REQUIRE_VISION=1`)
 * the probe is mandatory: Vision must decode every [KnownSymbols] entry. Under KGP's default
 * standalone simulator run Vision returns nothing, so the probe prints
 * [VisionOracle.UNAVAILABLE_MESSAGE] and passes.
 */
class VisionOracleProbeTest {

    @Test
    fun visionDecodesTheKnownSymbols() {
        val results = KnownSymbols.all.map { (matrix, text) -> Triple(matrix, text, VisionOracle.decode(matrix)) }
        val allDecoded = results.all { (_, text, payloads) -> payloads == listOf(text) }
        println(
            "Vision probe: required=${VisionOracle.isRequired} " +
                results.joinToString { (matrix, _, payloads) -> "${matrix.format}=$payloads" } +
                " [${VisionOracle.probeDiagnostics()}]",
        )
        if (allDecoded) return
        if (VisionOracle.isRequired) {
            fail(
                "SCANNER_REQUIRE_VISION=1 but Vision did not decode the known symbols: " +
                    results.joinToString { (matrix, _, payloads) -> "${matrix.format}=$payloads" },
            )
        }
        println(VisionOracle.UNAVAILABLE_MESSAGE)
    }

    @Test
    fun availableOrSkipAgreesWithTheProbe() {
        if (!VisionOracle.availableOrSkip()) return
        assertTrue(VisionOracle.isAvailable)
        VisionOracle.assertDecodes(KnownSymbols.qrAbcdefH, KnownSymbols.QR_ABCDEF_TEXT)
        VisionOracle.assertDecodes(KnownSymbols.ean13, KnownSymbols.EAN_13_TEXT)
    }

    @Test
    fun visionRejectsGarbage() {
        if (!VisionOracle.availableOrSkip()) return
        val blank = com.mena97villalobos.scanner.encoding.barcodeMatrixOf(
            com.mena97villalobos.scanner.BarcodeFormat.QR_CODE, 21, 21, BooleanArray(21 * 21), null,
        )
        assertEquals(emptyList(), VisionOracle.decode(blank))
    }
}
