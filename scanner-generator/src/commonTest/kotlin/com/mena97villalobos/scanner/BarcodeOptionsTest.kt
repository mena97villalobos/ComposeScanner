package com.mena97villalobos.scanner

import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotSame

/** Equality, hashing, copy, toString and defaults of the input types (spec C.2, C.3). */
class BarcodeOptionsTest {

    /** Asserts value semantics: equal to an independently built twin, unequal to each variant. */
    private fun <T : Any> assertValueSemantics(value: T, twin: T, variants: List<T>) {
        assertNotSame(value, twin)
        assertEquals(value, twin)
        assertEquals(value.hashCode(), twin.hashCode())
        assertEquals(value.toString(), twin.toString())
        for (variant in variants) {
            assertNotEquals(value, variant, "$variant")
            assertNotEquals(variant, value, "$variant")
        }
        assertNotEquals<Any?>(value, null)
        assertNotEquals<Any>(value, "not an option")
    }

    @Test
    fun barcodeOptionsDefaults() {
        val d = BarcodeOptions.Default
        assertEquals(BarcodeCharacterSet.UTF_8, d.characterSet)
        assertEquals(true, d.emitEci)
        assertEquals(QrCodeOptions.Default, d.qrCode)
        assertEquals(DataMatrixOptions.Default, d.dataMatrix)
        assertEquals(AztecOptions.Default, d.aztec)
        assertEquals(Pdf417Options.Default, d.pdf417)
        assertEquals(Code128Options.Default, d.code128)
        assertEquals(Code39Options.Default, d.code39)
        assertEquals(BarcodeOptions(), d)
    }

    @Test
    fun barcodeOptionsValueSemantics() {
        val value = BarcodeOptions(qrCode = QrCodeOptions(QrErrorCorrection.H))
        assertValueSemantics(
            value,
            BarcodeOptions(qrCode = QrCodeOptions(errorCorrection = QrErrorCorrection.H)),
            listOf(
                value.copy(characterSet = BarcodeCharacterSet.ISO_8859_1),
                value.copy(emitEci = false),
                value.copy(qrCode = QrCodeOptions.Default),
                value.copy(dataMatrix = DataMatrixOptions(DataMatrixShape.ANY)),
                value.copy(aztec = AztecOptions(errorCorrectionPercent = 50)),
                value.copy(pdf417 = Pdf417Options(compact = true)),
                value.copy(code128 = Code128Options(Code128CodeSet.B)),
                value.copy(code39 = Code39Options(fullAscii = true)),
            ),
        )
        assertEquals(value, value.copy())
        assertEquals(
            "BarcodeOptions(characterSet=UTF_8, emitEci=true, " +
                "qrCode=QrCodeOptions(errorCorrection=H, minVersion=1, maxVersion=40), " +
                "dataMatrix=DataMatrixOptions(shape=SQUARE), " +
                "aztec=AztecOptions(errorCorrectionPercent=33, form=AUTO, layers=0), " +
                "pdf417=Pdf417Options(errorCorrectionLevel=null, dataColumns=null, compact=false, rowHeight=3), " +
                "code128=Code128Options(codeSet=AUTO), code39=Code39Options(fullAscii=false, checkDigit=false))",
            value.toString(),
        )
    }

    @Test
    fun qrCodeOptions() {
        val value = QrCodeOptions(QrErrorCorrection.Q, 2, 10)
        assertEquals(QrCodeOptions(QrErrorCorrection.M, 1, 40), QrCodeOptions.Default)
        assertValueSemantics(
            value,
            QrCodeOptions(QrErrorCorrection.Q, 2, 10),
            listOf(value.copy(errorCorrection = QrErrorCorrection.L), value.copy(minVersion = 3), value.copy(maxVersion = 11)),
        )
        assertEquals("QrCodeOptions(errorCorrection=Q, minVersion=2, maxVersion=10)", value.toString())
    }

    @Test
    fun dataMatrixOptions() {
        val value = DataMatrixOptions(DataMatrixShape.RECTANGLE)
        assertEquals(DataMatrixShape.SQUARE, DataMatrixOptions.Default.shape)
        assertValueSemantics(value, DataMatrixOptions(DataMatrixShape.RECTANGLE), listOf(value.copy(shape = DataMatrixShape.ANY)))
        assertEquals("DataMatrixOptions(shape=RECTANGLE)", value.toString())
    }

    @Test
    fun aztecOptions() {
        val value = AztecOptions(40, AztecForm.FULL_RANGE, 12)
        assertEquals(AztecOptions(33, AztecForm.AUTO, 0), AztecOptions.Default)
        assertValueSemantics(
            value,
            AztecOptions(40, AztecForm.FULL_RANGE, 12),
            listOf(value.copy(errorCorrectionPercent = 41), value.copy(form = AztecForm.COMPACT), value.copy(layers = 13)),
        )
        assertEquals("AztecOptions(errorCorrectionPercent=40, form=FULL_RANGE, layers=12)", value.toString())
    }

    @Test
    fun pdf417Options() {
        val value = Pdf417Options(5, 6, true, 4)
        assertEquals(Pdf417Options(null, null, false, 3), Pdf417Options.Default)
        assertValueSemantics(
            value,
            Pdf417Options(5, 6, true, 4),
            listOf(
                value.copy(errorCorrectionLevel = null),
                value.copy(errorCorrectionLevel = 4),
                value.copy(dataColumns = null),
                value.copy(compact = false),
                value.copy(rowHeight = 3),
            ),
        )
        assertEquals("Pdf417Options(errorCorrectionLevel=5, dataColumns=6, compact=true, rowHeight=4)", value.toString())
    }

    @Test
    fun code128AndCode39Options() {
        assertEquals(Code128CodeSet.AUTO, Code128Options.Default.codeSet)
        val c128 = Code128Options(Code128CodeSet.C)
        assertValueSemantics(c128, Code128Options(Code128CodeSet.C), listOf(c128.copy(codeSet = Code128CodeSet.A)))
        assertEquals("Code128Options(codeSet=C)", c128.toString())

        assertEquals(Code39Options(fullAscii = false, checkDigit = false), Code39Options.Default)
        val c39 = Code39Options(fullAscii = true, checkDigit = true)
        assertValueSemantics(
            c39,
            Code39Options(fullAscii = true, checkDigit = true),
            listOf(c39.copy(fullAscii = false), c39.copy(checkDigit = false)),
        )
        assertEquals("Code39Options(fullAscii=true, checkDigit=true)", c39.toString())
    }

    @Test
    fun barcodeStyle() {
        val d = BarcodeStyle.Default
        assertEquals(Color.Black, d.foreground)
        assertEquals(Color.White, d.background)
        assertEquals(null, d.quietZone)
        assertEquals(BarcodeScaling.WHOLE_PIXELS, d.scaling)
        val value = BarcodeStyle(Color.Blue, Color.Yellow, 2, BarcodeScaling.FILL)
        assertValueSemantics(
            value,
            BarcodeStyle(Color.Blue, Color.Yellow, 2, BarcodeScaling.FILL),
            listOf(
                value.copy(foreground = Color.Red),
                value.copy(background = Color.Transparent),
                value.copy(quietZone = null),
                value.copy(quietZone = 3),
                value.copy(scaling = BarcodeScaling.WHOLE_PIXELS),
            ),
        )
        assertEquals(value, value.copy())
    }

    @Test
    fun constructorsNeverThrowOnOutOfRangeValues() {
        // Validation is encodeBarcode's job (InvalidOption); building the options must succeed.
        QrCodeOptions(minVersion = -5, maxVersion = 1000)
        AztecOptions(errorCorrectionPercent = -1, layers = 99)
        Pdf417Options(errorCorrectionLevel = 100, dataColumns = -3, rowHeight = 0)
        BarcodeStyle(quietZone = -10)
    }
}
