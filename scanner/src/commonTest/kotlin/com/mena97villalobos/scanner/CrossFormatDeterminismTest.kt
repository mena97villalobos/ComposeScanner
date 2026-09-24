package com.mena97villalobos.scanner

import com.mena97villalobos.scanner.testing.assertSuccess
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.fail

/**
 * Spec F.5 determinism across formats and platforms. The same cases, covering all 13 formats, text
 * and bytes, both character sets, ECI and non-default options, must give:
 * - the pinned symbol (size and a digest of the modules, quiet zone and encoded contents) and the
 *   pinned SVG and PNG exports, identically on the JVM and on iOS;
 * - the same result whatever was encoded before, in any order (no state leaks between formats or
 *   calls).
 *
 * The per-format golden suites pin a few symbols of their own format; this test is the one place
 * where every format, and the exports of real encoder output, are pinned together. After a
 * deliberate encoder or export change, replace [PINNED] with the table the failure message prints.
 */
class CrossFormatDeterminismTest {

    /** One encode request. */
    private class Case(
        val name: String,
        val format: BarcodeFormat,
        val text: String?,
        val bytes: ByteArray?,
        val options: BarcodeOptions = BarcodeOptions.Default,
    ) {
        fun encode(): BarcodeEncodingResult =
            if (text != null) {
                encodeBarcode(text.toCharArray().concatToString(), format, options)
            } else {
                encodeBarcode(bytes!!.copyOf(), format, options)
            }
    }

    @Test
    fun everyFormatGivesThePinnedSymbolAndExportsOnEveryPlatform() {
        val actual = cases.joinToString("\n") { case ->
            val matrix = case.encode().assertSuccess(case.name)
            "${case.name}: ${matrix.width}x${matrix.height} m=${digest(matrix)} " +
                "svg=${digest(matrix.toSvg(moduleSize = 2))} png=${digest(matrix.toPng(moduleSizePx = 2))}"
        }
        if (actual != PINNED.trimIndent()) {
            val expected = PINNED.trimIndent().lines().toSet()
            val changed = actual.lines().filterNot { it in expected }
            fail("Symbols or exports differ from the pinned ones:\n${changed.joinToString("\n")}\n\nFull table:\n$actual")
        }
    }

    @Test
    fun resultsDoNotDependOnWhatWasEncodedBefore() {
        val forward = cases.map { it.encode() }
        val backward = cases.reversed().map { it.encode() }.reversed()
        val interleaved = cases.indices.sortedBy { (it * 7) % cases.size }.associateWith { cases[it].encode() }
        for ((i, case) in cases.withIndex()) {
            assertEquals(forward[i], backward[i], "${case.name}: encoding in reverse order changed the result")
            assertEquals(forward[i], interleaved[i], "${case.name}: encoding in another order changed the result")
            val first = forward[i].assertSuccess(case.name)
            val second = backward[i].assertSuccess(case.name)
            assertNotSame(first, second, "${case.name}: results are not shared between calls")
            assertEquals(first.hashCode(), second.hashCode(), "${case.name}: hashCode")
            assertEquals(first.toSvg(), second.toSvg(), "${case.name}: SVG")
            assertEquals(first.toPng().toList(), second.toPng().toList(), "${case.name}: PNG")
        }
    }

    private companion object {
        val latin1 = BarcodeOptions(characterSet = BarcodeCharacterSet.ISO_8859_1)
        val noEci = BarcodeOptions(emitEci = false)
        val allBytes = ByteArray(256) { it.toByte() }

        val cases: List<Case> = listOf(
            Case("qr-url", BarcodeFormat.QR_CODE, "https://github.com/mena97villalobos/ComposeScanner", null),
            Case("qr-utf8-eci-H", BarcodeFormat.QR_CODE, "héllo 日本 😀", null,
                BarcodeOptions(qrCode = QrCodeOptions(QrErrorCorrection.H))),
            Case("qr-numeric-L-v5", BarcodeFormat.QR_CODE, "01234567890123456789", null,
                BarcodeOptions(qrCode = QrCodeOptions(QrErrorCorrection.L, minVersion = 5))),
            Case("qr-latin1-eci3", BarcodeFormat.QR_CODE, "Café crème", null, latin1),
            Case("qr-bytes", BarcodeFormat.QR_CODE, null, allBytes),
            Case("dm-sample", BarcodeFormat.DATA_MATRIX, "ComposeScanner 2026", null),
            Case("dm-rectangle", BarcodeFormat.DATA_MATRIX, "Hello", null,
                BarcodeOptions(dataMatrix = DataMatrixOptions(DataMatrixShape.RECTANGLE))),
            Case("dm-any-digits", BarcodeFormat.DATA_MATRIX, "012345678901234567", null,
                BarcodeOptions(dataMatrix = DataMatrixOptions(DataMatrixShape.ANY))),
            Case("dm-utf8-eci", BarcodeFormat.DATA_MATRIX, "héllo 日本 😀", null),
            Case("dm-macro05", BarcodeFormat.DATA_MATRIX, "[)>\u001E05\u001DABC123\u001E\u0004", null),
            Case("dm-c40-x12-edifact", BarcodeFormat.DATA_MATRIX, "ABCDEFGH*>12345678.:;<=>?@ABCDEF", null),
            Case("dm-bytes", BarcodeFormat.DATA_MATRIX, null, allBytes),
            Case("aztec-sample", BarcodeFormat.AZTEC, "Hello, Aztec!", null),
            Case("aztec-full-range", BarcodeFormat.AZTEC, "Hello, Aztec!", null,
                BarcodeOptions(aztec = AztecOptions(form = AztecForm.FULL_RANGE))),
            Case("aztec-compact-4-ec95", BarcodeFormat.AZTEC, "0123456789", null,
                BarcodeOptions(aztec = AztecOptions(errorCorrectionPercent = 95, form = AztecForm.COMPACT, layers = 4))),
            Case("aztec-utf8-eci", BarcodeFormat.AZTEC, "héllo 日本 😀", null),
            Case("aztec-bytes", BarcodeFormat.AZTEC, null, allBytes),
            Case("pdf417-sample", BarcodeFormat.PDF_417, "PDF417 boarding pass sample 1234567890", null),
            Case("pdf417-ec5-cols6-rows4", BarcodeFormat.PDF_417, "M1DOE/JOHN E1234567 SFOLAXUA 0123 245Y012C0001 100", null,
                BarcodeOptions(pdf417 = Pdf417Options(errorCorrectionLevel = 5, dataColumns = 6, rowHeight = 4))),
            Case("pdf417-compact", BarcodeFormat.PDF_417, "COMPACT pdf417", null,
                BarcodeOptions(pdf417 = Pdf417Options(compact = true))),
            Case("pdf417-numeric", BarcodeFormat.PDF_417, "12345678901234567890123456789012345678901234", null),
            Case("pdf417-latin1-no-eci", BarcodeFormat.PDF_417, "Café crème", null,
                BarcodeOptions(characterSet = BarcodeCharacterSet.ISO_8859_1, emitEci = false)),
            Case("pdf417-bytes", BarcodeFormat.PDF_417, null, allBytes),
            Case("ean13", BarcodeFormat.EAN_13, "590123412345", null),
            Case("ean8", BarcodeFormat.EAN_8, "9638507", null),
            Case("upca", BarcodeFormat.UPC_A, "03600029145", null),
            Case("upce", BarcodeFormat.UPC_E, "0123456", null),
            Case("code128-auto", BarcodeFormat.CODE_128, "ComposeScanner-128", null),
            Case("code128-set-c", BarcodeFormat.CODE_128, "12345678", null,
                BarcodeOptions(code128 = Code128Options(Code128CodeSet.C))),
            Case("code128-controls", BarcodeFormat.CODE_128, "\u0001A\u0000z\u007F", null),
            Case("code39", BarcodeFormat.CODE_39, "CODE39", null),
            Case("code39-full-ascii-check", BarcodeFormat.CODE_39, "abc\$/", null,
                BarcodeOptions(code39 = Code39Options(fullAscii = true, checkDigit = true))),
            Case("code93", BarcodeFormat.CODE_93, "TEST93", null),
            Case("code93-extended", BarcodeFormat.CODE_93, "abc\u0000", null),
            Case("codabar", BarcodeFormat.CODABAR, "A40156B", null),
            Case("codabar-aliases", BarcodeFormat.CODABAR, "t123n", null),
            Case("itf", BarcodeFormat.ITF, "00012345678905", null),
            Case("qr-no-eci", BarcodeFormat.QR_CODE, "héllo", null, noEci),
        )

        /** FNV-1a (64 bit) over [matrix]'s format, size, quiet zone, encoded contents and modules. */
        fun digest(matrix: BarcodeMatrix): String {
            var h = FNV_OFFSET
            fun mix(value: Int) {
                h = (h xor (value.toLong() and 0xFFFFFFFFL)) * FNV_PRIME
            }
            matrix.format.name.forEach { mix(it.code) }
            mix(matrix.width)
            mix(matrix.height)
            with(matrix.quietZone) { mix(left); mix(top); mix(right); mix(bottom) }
            matrix.encodedContents?.forEach { mix(it.code) } ?: mix(-1)
            for (y in 0 until matrix.height) for (x in 0 until matrix.width) mix(if (matrix[x, y]) 1 else 0)
            return hex(h)
        }

        fun digest(text: String): String {
            var h = FNV_OFFSET
            for (c in text) h = (h xor c.code.toLong()) * FNV_PRIME
            return hex(h)
        }

        fun digest(bytes: ByteArray): String {
            var h = FNV_OFFSET
            for (b in bytes) h = (h xor (b.toLong() and 0xFF)) * FNV_PRIME
            return "${bytes.size}B:${hex(h)}"
        }

        fun hex(value: Long): String = value.toULong().toString(16).padStart(16, '0')

        const val FNV_OFFSET: Long = -0x340d631b7bdddcdbL // 0xcbf29ce484222325
        const val FNV_PRIME: Long = 0x100000001b3L

        /** Computed on the JVM; the iOS run must give the same table. */
        const val PINNED: String = """
        qr-url: 33x33 m=cd11b8e9f981fa7e svg=90848773eff961f6 png=438B:6413dca4494d8b27
        qr-utf8-eci-H: 29x29 m=70bb7b564f3ec47c svg=12b9e7ffbd823f6a png=368B:d3b97805933f5023
        qr-numeric-L-v5: 37x37 m=48e9b31795dcbe9c svg=58655ebb2da43f58 png=442B:0ea7f11fa4387f56
        qr-latin1-eci3: 21x21 m=efe7126f08cd686e svg=e9cadf332be6f425 png=239B:86afb949addd1bbd
        qr-bytes: 65x65 m=230f4b0d276432de svg=518773f3b824d219 png=1269B:d7b887cb53d37723
        dm-sample: 18x18 m=734645d9e8818acb svg=79596c560a11d976 png=204B:d3b373a9d05760b9
        dm-rectangle: 18x8 m=bf2c1cbfb0a90650 svg=417e97c972f83316 png=134B:161a6df1b483da15
        dm-any-digits: 32x8 m=8fe7b42a476ab088 svg=d88bcf01b36ee940 png=170B:86f6d8dfa7758e3d
        dm-utf8-eci: 20x20 m=76999c770a79b97c svg=61a51805fd412563 png=235B:c4c07334e682eb45
        dm-macro05: 14x14 m=84d6d64a6eead08b svg=98af71fbe7341468 png=164B:a9218a29fba1761b
        dm-c40-x12-edifact: 22x22 m=43a8b9965b83619d svg=c071999d359629cd png=253B:1ba62db1ffa86316
        dm-bytes: 64x64 m=c44343f2c9741b04 svg=e2b70f58ed495475 png=1174B:de32432e128f743d
        aztec-sample: 19x19 m=627235b28d4edfe8 svg=564b7be24d562e42 png=230B:927d480d253932dc
        aztec-full-range: 19x19 m=501760dbc4efe7a2 svg=76b722dd9b322bdf png=219B:2f3708a18e304361
        aztec-compact-4-ec95: 27x27 m=825013260a6533d1 svg=7713fc897f0f271f png=342B:c8af0316d0f8da6d
        aztec-utf8-eci: 23x23 m=286014313a5e008e svg=ffcbe5ed957b9252 png=280B:29b0bb80b00e5b6d
        aztec-bytes: 57x57 m=c11e526f781fbd3c svg=10fc803541385518 png=1038B:3f2f79cbe6a85c36
        pdf417-sample: 137x24 m=0dc75b1f24a6bebd svg=6767397b7494d14b png=325B:31699a96bfa31ede
        pdf417-ec5-cols6-rows4: 171x64 m=d6a5327d31b7b7f1 svg=f780a88243cc931c png=729B:eb06adcdef7c8aec
        pdf417-compact: 86x18 m=8aa8307b2d3eb6ff svg=7a8aff1cbf15cf29 png=211B:adbf2fbe5c10d427
        pdf417-numeric: 137x21 m=b4d27c73103c2329 svg=1e00b59c4ba1d7f1 png=295B:f51a71e385b3a86c
        pdf417-latin1-no-eci: 120x21 m=8cf75b2ce88292ab svg=e530c7d0000f4113 png=262B:1f12a1531e26db21
        pdf417-bytes: 307x54 m=f283e1636e3b3a7a svg=a5d519e0284f3a28 png=1405B:bc50fc80556754b9
        ean13: 95x1 m=288aa5e59bbcbaf9 svg=b03b9f43cfdfd8d3 png=147B:ab574780e05ee6b8
        ean8: 67x1 m=a0805adbaa8092ae svg=cf0f3ea196e73f17 png=125B:b33f800b6604ebd4
        upca: 95x1 m=1429bd54e7f0e62b svg=e068a32b82ed58d9 png=145B:8a458c09b03c7d85
        upce: 51x1 m=19705a84262b3feb svg=c2f41eeb070ea04b png=122B:b4aa66e784469e39
        code128-auto: 233x1 m=83942fe0e4e25ff4 svg=d0ccd8b79fb64589 png=189B:13a5b13fa129c68f
        code128-set-c: 79x1 m=99cbb64f542edb6e svg=d608ac569ca567b0 png=124B:0d9149ab310dcbf9
        code128-controls: 101x1 m=e1b5eda0929dbad9 svg=78ce2f994a59f6db png=130B:e7afd54afc684193
        code39: 127x1 m=6c7ff61de5a0ff24 svg=806fdcfc3f6d0a7d png=141B:f30bd657749aec93
        code39-full-ascii-check: 207x1 m=f0a7b1bf0d4cb90f svg=1c235cfc9b09ec0f png=161B:63af59e9a896cb0d
        code93: 91x1 m=6581e1fb536b506e svg=c3c42b9268fec305 png=129B:34f5d91515c880a9
        code93-extended: 109x1 m=1101b562d64052a4 svg=c30b28156a080527 png=135B:38d2a80d88d3af12
        codabar: 87x1 m=7ace5268a768f778 svg=dcfde0c31ba4da5f png=127B:e6631ee7867a5eb9
        codabar-aliases: 63x1 m=f42733712584f7ac svg=9a168e12b7dea74e png=117B:e3b3f75c07a740c0
        itf: 135x1 m=c62f102a10d888bf svg=dbf320e80a2ecd9c png=144B:bdc7f6dc024a15c8
        qr-no-eci: 21x21 m=8998e7fc16b9b9ea svg=4437a496deebf25e png=237B:02c7b53d39838bde
        """
    }
}
