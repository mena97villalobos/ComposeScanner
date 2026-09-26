package com.mena97villalobos.scanner.bench

import com.mena97villalobos.scanner.AztecForm
import com.mena97villalobos.scanner.AztecOptions
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.QrCodeOptions
import com.mena97villalobos.scanner.QrErrorCorrection
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.toPng
import com.mena97villalobos.scanner.toSvg
import kotlin.test.Test
import kotlin.time.Duration
import kotlin.time.TimeSource

/**
 * Non-gating timings for the largest symbols on Kotlin/Native (spec C.8 / F.5), printed to the test
 * output. `BarcodeImage` encodes synchronously in `remember`, so these numbers decide whether it
 * should ever move encoding off the main thread: spec C.8 asks for an issue if typical payloads
 * (300 characters or fewer) take more than 4 ms. Nothing is asserted, because simulator timings on
 * a shared CI machine are too noisy to gate on; debug test binaries are also slower than release.
 */
class GenerationBenchmarkTest {

    private class Case(val name: String, val run: () -> Unit)

    @Test
    fun logEncodingTimes() {
        val typical = "https://example.com/tickets/" + "A1b2C3d4".repeat(34) // 300 chars
        val cases = listOf(
            Case("QR v40-L, 2953 bytes") {
                encodeBarcode(ByteArray(2953) { (it * 31).toByte() }, BarcodeFormat.QR_CODE,
                    BarcodeOptions(qrCode = QrCodeOptions(QrErrorCorrection.L))).assertSuccess()
            },
            Case("Aztec full-range 32 layers") {
                encodeBarcode("0123456789".repeat(300), BarcodeFormat.AZTEC,
                    BarcodeOptions(aztec = AztecOptions(errorCorrectionPercent = 5, form = AztecForm.FULL_RANGE, layers = 32)))
                    .assertSuccess()
            },
            Case("Data Matrix 144x144, 3116 digits") {
                encodeBarcode("1234567890".repeat(312).take(3116), BarcodeFormat.DATA_MATRIX).assertSuccess()
            },
            Case("PDF417, 1,000 bytes") {
                encodeBarcode(ByteArray(1000) { (it * 7).toByte() }, BarcodeFormat.PDF_417).assertSuccess()
            },
            Case("QR, typical 300 chars") { encodeBarcode(typical, BarcodeFormat.QR_CODE).assertSuccess() },
            Case("Data Matrix, typical 300 chars") { encodeBarcode(typical, BarcodeFormat.DATA_MATRIX).assertSuccess() },
            Case("Aztec, typical 300 chars") { encodeBarcode(typical, BarcodeFormat.AZTEC).assertSuccess() },
            Case("PDF417, typical 300 chars") { encodeBarcode(typical, BarcodeFormat.PDF_417).assertSuccess() },
            Case("Code 128, 80 chars") { encodeBarcode(typical.take(80), BarcodeFormat.CODE_128).assertSuccess() },
            Case("QR v40 to PNG at 8 px + SVG") {
                val matrix = encodeBarcode(ByteArray(2953) { it.toByte() }, BarcodeFormat.QR_CODE,
                    BarcodeOptions(qrCode = QrCodeOptions(QrErrorCorrection.L))).assertSuccess()
                matrix.toPng(moduleSizePx = 8)
                matrix.toSvg()
            },
        )
        for (case in cases) {
            case.run() // warm-up, and fails loudly if the case stopped encoding
            val samples = List(RUNS) { measure(case.run) }.sorted()
            println("GenerationBenchmark: ${case.name}: median ${samples[RUNS / 2]}, min ${samples.first()}, max ${samples.last()} ($RUNS runs)")
        }
    }

    private fun measure(block: () -> Unit): Duration {
        val mark = TimeSource.Monotonic.markNow()
        block()
        return mark.elapsedNow()
    }

    private companion object {
        const val RUNS = 5
    }
}
