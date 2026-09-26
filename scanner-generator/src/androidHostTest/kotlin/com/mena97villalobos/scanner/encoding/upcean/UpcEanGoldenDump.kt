package com.mena97villalobos.scanner.encoding.upcean

import com.google.zxing.oned.EAN13Writer
import com.google.zxing.oned.EAN8Writer
import com.google.zxing.oned.UPCEWriter
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.testing.assertSuccess
import com.mena97villalobos.scanner.testing.modules
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Writes `build/goldens/UpcEanGoldens.kt` (relative to the `scanner-generator` module) from this
 * library's encoder, for copying into `commonTest/.../encoding/upcean/UpcEanGoldens.kt` (spec F.3),
 * and checks that every committed golden is exactly what ZXing 3.5.4's writers produce for its
 * input, so the goldens the iOS tests run against are ZXing-verified.
 */
class UpcEanGoldenDump {

    /** ZXing's modules for [contents] as a `0`/`1` string (no margin). */
    private fun zxingModules(format: BarcodeFormat, contents: String): String {
        val modules = when (format) {
            BarcodeFormat.EAN_13 -> EAN13Writer().encode(contents)
            BarcodeFormat.EAN_8 -> EAN8Writer().encode(contents)
            // UPCAWriter writes "0" + contents with EAN13Writer.
            BarcodeFormat.UPC_A -> EAN13Writer().encode("0$contents")
            BarcodeFormat.UPC_E -> UPCEWriter().encode(contents)
            else -> error("not an EAN/UPC format: $format")
        }
        return modules.joinToString("") { if (it) "1" else "0" }
    }

    @Test
    fun dumpGoldens() {
        val entries = INPUTS.map { (format, contents) ->
            val matrix = encodeBarcode(contents, format).assertSuccess("$format $contents")
            val modules = matrix.modules().joinToString("") { if (it) "1" else "0" }
            assertEquals(zxingModules(format, contents), modules, "$format $contents: parity with ZXing before dumping")
            Triple(format, contents, (matrix.encodedContents ?: error("no contents")) to modules)
        }
        val source = buildString {
            append(HEADER)
            for ((format, contents, result) in entries) {
                append("        Golden(\n")
                append("            BarcodeFormat.${format.name}, \"$contents\", \"${result.first}\",\n")
                append("            \"${result.second}\",\n")
                append("        ),\n")
            }
            append("    )\n}\n")
        }
        val dir = File("build/goldens").absoluteFile.apply { mkdirs() }
        val out = File(dir, "UpcEanGoldens.kt")
        out.writeText(source)
        println("Wrote ${entries.size} EAN/UPC goldens to $out")
    }

    @Test
    fun committedGoldensAreTheDumpInputsAndMatchZxing() {
        assertEquals(INPUTS, UpcEanGoldens.all.map { it.format to it.contents }, "re-run the dump after changing INPUTS")
        for (golden in UpcEanGoldens.all) {
            val label = "${golden.format} ${golden.contents}"
            assertEquals(zxingModules(golden.format, golden.contents), golden.modules, label)
            // ZXing validates the golden's check digit when it is given the full contents.
            val full = if (golden.format == BarcodeFormat.UPC_A) "0${golden.encodedContents}" else golden.encodedContents
            val fullFormat = if (golden.format == BarcodeFormat.UPC_A) BarcodeFormat.EAN_13 else golden.format
            assertEquals(golden.modules, zxingModules(fullFormat, full), "$label with its check digit")
        }
    }

    private companion object {
        /** What the goldens encode: 5 to 7 inputs per format, mixing computed and supplied check digits. */
        val INPUTS: List<Pair<BarcodeFormat, String>> = listOf(
            BarcodeFormat.EAN_13 to "590123412345",
            BarcodeFormat.EAN_13 to "4006381333931",
            BarcodeFormat.EAN_13 to "9780306406157",
            BarcodeFormat.EAN_13 to "000000000000",
            BarcodeFormat.EAN_13 to "212345678901",
            BarcodeFormat.EAN_8 to "9638507",
            BarcodeFormat.EAN_8 to "96385074",
            BarcodeFormat.EAN_8 to "12345670",
            BarcodeFormat.EAN_8 to "0000000",
            BarcodeFormat.EAN_8 to "5512345",
            BarcodeFormat.UPC_A to "03600029145",
            BarcodeFormat.UPC_A to "036000291452",
            BarcodeFormat.UPC_A to "12345678901",
            BarcodeFormat.UPC_A to "485963095124",
            BarcodeFormat.UPC_A to "00000000000",
            BarcodeFormat.UPC_E to "0123450",
            BarcodeFormat.UPC_E to "0123453",
            BarcodeFormat.UPC_E to "0123454",
            BarcodeFormat.UPC_E to "01234565",
            BarcodeFormat.UPC_E to "0509689",
            BarcodeFormat.UPC_E to "12345670",
            BarcodeFormat.UPC_E to "1123456",
        )

        val HEADER: String = """
            |package com.mena97villalobos.scanner.encoding.upcean
            |
            |import com.mena97villalobos.scanner.BarcodeFormat
            |
            |/**
            | * Golden EAN-13, EAN-8, UPC-A and UPC-E symbols, checked by [UpcEanGoldenTest] on the JVM and
            | * on iOS.
            | *
            | * Generated by the host test `UpcEanGoldenDump` (which writes `build/goldens/UpcEanGoldens.kt`)
            | * from this library's encoder after it passed bit-exact parity with ZXing 3.5.4; the same test
            | * re-checks every entry against ZXing's writers. Regenerate instead of editing by hand.
            | */
            |object UpcEanGoldens {
            |
            |    /**
            |     * One golden symbol.
            |     *
            |     * @property format the requested format.
            |     * @property contents the input to encode.
            |     * @property encodedContents the expected `encodedContents`.
            |     * @property modules the expected modules from left to right, `1` for a bar, no quiet zone.
            |     */
            |    class Golden(val format: BarcodeFormat, val contents: String, val encodedContents: String, val modules: String)
            |
            |    /** Every golden, 5 to 7 per format. */
            |    val all: List<Golden> = listOf(
            |
        """.trimMargin()
    }
}
