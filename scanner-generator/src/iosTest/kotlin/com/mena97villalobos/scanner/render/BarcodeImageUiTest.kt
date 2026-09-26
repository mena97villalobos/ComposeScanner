// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.render

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeEncodingResult
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeImage
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.BarcodeScaling
import com.mena97villalobos.scanner.BarcodeStyle
import com.mena97villalobos.scanner.EncodingBarcodeImage
import com.mena97villalobos.scanner.drawBarcode
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.rememberBarcodePainter
import com.mena97villalobos.scanner.testing.KnownSymbols
import com.mena97villalobos.scanner.testing.VisionOracle
import com.mena97villalobos.scanner.toImageBitmap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Spec F.4 WP7 (iosTest): BarcodeImage under runComposeUiTest: the failure slot and a single
 * onEncodingFailed per distinct error, no re-encode for equal options, semantics, RTL, intrinsic
 * sizing, and pixels identical to toImageBitmap.
 */
@OptIn(ExperimentalTestApi::class)
class BarcodeImageUiTest {

    private val qr = KnownSymbols.qrAbcdefH // 29 modules a side with its quiet zone
    private val ean13 = KnownSymbols.ean13 // 113 modules wide, nominal bar height 69

    /** Whole pixels per module of the default 4.dp (2-D) or 2.dp (linear) at the test density. */
    private fun ComposeUiTest.modulePx(linear: Boolean): Int =
        with(density) { (if (linear) 2.dp else 4.dp).toPx() }.let { kotlin.math.floor(it + 0.5f).toInt().coerceAtLeast(1) }

    private fun ComposeUiTest.sizeOf(tag: String): IntSize = onNodeWithTag(tag).fetchSemanticsNode().size

    @Test
    fun failureShowsTheSlotAndFiresOncePerDistinctError() = runComposeUiTest {
        val errors = mutableListOf<BarcodeEncodingError>()
        var recompositions by mutableStateOf(0)
        var format by mutableStateOf(BarcodeFormat.QR_CODE)
        setContent {
            val generation = recompositions
            BarcodeImage(
                contents = "",
                format = format,
                contentDescription = "Ticket",
                modifier = Modifier.testTag("barcode"),
                // A new lambda instance on every recomposition must not fire again.
                onEncodingFailed = { if (generation >= 0) errors += it },
                encodingFailedContent = { BasicText("failed: ${it.format}", Modifier.testTag("slot")) },
            )
        }
        waitForIdle()
        onNodeWithTag("slot").assertExists()
        onNodeWithText("failed: QR_CODE").assertExists()
        assertEquals(listOf<BarcodeEncodingError>(BarcodeEncodingError.EmptyContents(BarcodeFormat.QR_CODE)), errors)

        repeat(3) {
            recompositions++
            waitForIdle()
        }
        assertEquals(1, errors.size, "recomposition fired onEncodingFailed again: $errors")

        // A distinct error fires once more.
        format = BarcodeFormat.AZTEC
        waitForIdle()
        onNodeWithText("failed: AZTEC").assertExists()
        assertEquals(BarcodeEncodingError.EmptyContents(BarcodeFormat.AZTEC), errors.last())
        assertEquals(2, errors.size)
    }

    @Test
    fun defaultFailureContentShowsTheErrorWithoutThePayload() = runComposeUiTest {
        setContent {
            BarcodeImage("s3cr3t", BarcodeFormat.UNKNOWN, contentDescription = null, Modifier.size(300.dp, 100.dp))
        }
        waitForIdle()
        onNodeWithText("Cannot encode UNKNOWN", substring = true).assertExists()
        onAllNodesWithText("s3cr3t", substring = true).assertCountEquals(0)
    }

    @Test
    fun equalButNewlyAllocatedOptionsDoNotReEncode() = runComposeUiTest {
        var encodes = 0
        var options by mutableStateOf(BarcodeOptions(), neverEqualPolicy())
        var description by mutableStateOf("a")
        val counting: (String, BarcodeFormat, BarcodeOptions) -> BarcodeEncodingResult = { c, f, o ->
            encodes++
            encodeBarcode(c, f, o)
        }
        setContent {
            EncodingBarcodeImage("hello", BarcodeFormat.QR_CODE, description, options = options, encoder = counting)
        }
        waitForIdle()
        assertEquals(1, encodes)
        // A new, equal instance together with another changed argument, so the composable really
        // recomposes rather than being skipped.
        repeat(3) { i ->
            options = BarcodeOptions()
            description = "b$i"
            waitForIdle()
        }
        assertEquals(1, encodes, "equal options re-encoded")
        options = BarcodeOptions(emitEci = false)
        waitForIdle()
        assertEquals(2, encodes, "different options must re-encode")
    }

    @Test
    fun successDrawsTheEncodedMatrix() = runComposeUiTest {
        setContent {
            EncodingBarcodeImage(
                "ABCDEF", BarcodeFormat.QR_CODE, "Known symbol", Modifier.testTag("barcode"),
                encoder = { _, _, _ -> BarcodeEncodingResult.Success(qr) },
            )
        }
        waitForIdle()
        val module = modulePx(linear = false)
        assertEquals(IntSize(29 * module, 29 * module), sizeOf("barcode"))
        val expected = qr.toImageBitmap(module).argb()
        assertSamePixels(expected, onNodeWithTag("barcode").captureToImage().argb(), 29 * module, "success")
    }

    @Test
    fun contentDescriptionAndRoleImage() = runComposeUiTest {
        setContent {
            Column {
                BarcodeImage(qr, "Boarding pass", Modifier.testTag("described"))
                BarcodeImage(qr, null, Modifier.testTag("decorative"))
            }
        }
        waitForIdle()
        onNodeWithContentDescription("Boarding pass")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Image))
        onNodeWithTag("decorative")
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Role))
        // The payload is never used as a description.
        onAllNodesWithContentDescription(KnownSymbols.QR_ABCDEF_TEXT, substring = true).assertCountEquals(0)
    }

    @Test
    fun rightToLeftGivesIdenticalPixels() = runComposeUiTest {
        var direction by mutableStateOf(LayoutDirection.Ltr)
        var scaling by mutableStateOf(BarcodeScaling.WHOLE_PIXELS)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                Column {
                    BarcodeImage(ean13, "EAN", Modifier.testTag("linear").size(300.dp, 90.dp), BarcodeStyle(scaling = scaling))
                    BarcodeImage(qr, "QR", Modifier.testTag("square").size(130.dp, 100.dp), BarcodeStyle(scaling = scaling))
                }
            }
        }
        for (s in BarcodeScaling.entries) {
            scaling = s
            direction = LayoutDirection.Ltr
            waitForIdle()
            val ltr = listOf("linear", "square").map { onNodeWithTag(it).captureToImage() }
            direction = LayoutDirection.Rtl
            waitForIdle()
            val rtl = listOf("linear", "square").map { onNodeWithTag(it).captureToImage() }
            for (i in ltr.indices) assertSamePixels(ltr[i].argb(), rtl[i].argb(), ltr[i].width, "$s node $i RTL")
        }
    }

    @Test
    fun unconstrainedMatrixImageTakesItsIntrinsicSize() = runComposeUiTest {
        setContent {
            Box(Modifier.wrapContentSize(unbounded = true)) {
                Column {
                    BarcodeImage(qr, null, Modifier.testTag("qr"))
                    BarcodeImage(ean13, null, Modifier.testTag("ean"))
                    BarcodeImage(qr, null, Modifier.testTag("qr-zone"), BarcodeStyle(quietZone = 0))
                }
            }
        }
        waitForIdle()
        val m2 = modulePx(linear = false)
        val m1 = modulePx(linear = true)
        assertEquals(IntSize(29 * m2, 29 * m2), sizeOf("qr"))
        assertEquals(IntSize(113 * m1, 69 * m1), sizeOf("ean"))
        assertEquals(IntSize(21 * m2, 21 * m2), sizeOf("qr-zone"))
    }

    @Test
    fun constraintsWinAndShrinkKeepsTheAspectRatio() = runComposeUiTest {
        setContent {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                BarcodeImage(qr, null, Modifier.testTag("fixed").size(200.dp))
                Box(Modifier.width(58.dp)) { BarcodeImage(qr, null, Modifier.testTag("narrow")) }
                Box(Modifier.width(300.dp)) { BarcodeImage(qr, null, Modifier.testTag("wide").fillMaxWidth()) }
                BarcodeImage("", BarcodeFormat.QR_CODE, null, Modifier.testTag("failed").size(120.dp, 40.dp))
            }
        }
        waitForIdle()
        val px = { dp: Int -> with(density) { dp.dp.roundToPx() } }
        assertEquals(IntSize(px(200), px(200)), sizeOf("fixed"))
        // 116.dp does not fit 58.dp: it shrinks uniformly (an unbounded height in a scrolling column).
        assertEquals(IntSize(px(58), px(58)), sizeOf("narrow"))
        // fillMaxWidth fixes the width; the height stays intrinsic.
        assertEquals(IntSize(px(300), 29 * modulePx(linear = false)), sizeOf("wide"))
        // The failure content fills the same bounds the symbol would.
        assertEquals(IntSize(px(120), px(40)), sizeOf("failed"))
    }

    @Test
    fun aHeightLimitDoesNotNarrowALinearSymbol() = runComposeUiTest {
        setContent {
            Box(Modifier.wrapContentSize(unbounded = true)) {
                Column {
                    BarcodeImage(ean13, null, Modifier.testTag("ean").height(40.dp))
                    BarcodeImage(qr, null, Modifier.testTag("qr").height(40.dp))
                }
            }
        }
        waitForIdle()
        val px = { dp: Int -> with(density) { dp.dp.roundToPx() } }
        val m1 = modulePx(linear = true)
        // The full intrinsic width, so WHOLE_PIXELS keeps m1 pixels per module over 40.dp of bars.
        assertEquals(IntSize(113 * m1, px(40)), sizeOf("ean"))
        val expected = renderToBitmap(113 * m1, px(40)) { drawBarcode(ean13) }.argb()
        assertSamePixels(expected, onNodeWithTag("ean").captureToImage().argb(), 113 * m1, "height-limited EAN-13")
        // A 2-D symbol still shrinks keeping its aspect ratio.
        assertEquals(IntSize(px(40), px(40)), sizeOf("qr"))
    }

    @Test
    fun intrinsicMeasurementsFollowTheMeasuredSize() = runComposeUiTest {
        setContent {
            Box(Modifier.wrapContentSize(unbounded = true)) {
                Column {
                    // IntrinsicSize parents with no other limit: the intrinsic size.
                    Row(Modifier.testTag("row-min").height(IntrinsicSize.Min)) { BarcodeImage(qr, null) }
                    Row(Modifier.testTag("row-max").height(IntrinsicSize.Max)) { BarcodeImage(ean13, null) }
                    Column(Modifier.testTag("col-min").width(IntrinsicSize.Min)) {
                        BarcodeImage(qr, null, style = BarcodeStyle(quietZone = 0))
                    }
                    Column(Modifier.testTag("col-max").width(IntrinsicSize.Max)) { BarcodeImage(ean13, null) }
                    // Intrinsic queries with a limit on the other axis.
                    BarcodeImage(qr, null, Modifier.testTag("qr-h").height(40.dp).width(IntrinsicSize.Max))
                    BarcodeImage(qr, null, Modifier.testTag("qr-w").width(58.dp).height(IntrinsicSize.Min))
                    BarcodeImage(ean13, null, Modifier.testTag("ean-h").height(40.dp).width(IntrinsicSize.Min))
                    BarcodeImage(ean13, null, Modifier.testTag("ean-w").width(100.dp).height(IntrinsicSize.Max))
                }
            }
        }
        waitForIdle()
        val px = { dp: Int -> with(density) { dp.dp.roundToPx() } }
        val m2 = modulePx(linear = false)
        val m1 = modulePx(linear = true)
        assertEquals(29 * m2, sizeOf("row-min").height)
        assertEquals(69 * m1, sizeOf("row-max").height)
        assertEquals(21 * m2, sizeOf("col-min").width)
        assertEquals(113 * m1, sizeOf("col-max").width)
        // 2-D: the other axis follows the aspect ratio.
        assertEquals(IntSize(px(40), px(40)), sizeOf("qr-h"))
        assertEquals(IntSize(px(58), px(58)), sizeOf("qr-w"))
        // Linear: each axis on its own.
        assertEquals(IntSize(113 * m1, px(40)), sizeOf("ean-h"))
        assertEquals(IntSize(px(100), 69 * m1), sizeOf("ean-w"))
    }

    @Test
    fun composableAndPainterPixelsEqualToImageBitmap() = runComposeUiTest {
        val branded = BarcodeStyle(foreground = Color(0xFF0B1F4B), background = Color(0xFFFFF4CC))
        setContent {
            Column {
                BarcodeImage(qr, null, Modifier.testTag("qr"))
                BarcodeImage(ean13, null, Modifier.testTag("ean"), branded)
                Image(rememberBarcodePainter(qr, branded), contentDescription = null, Modifier.testTag("painter"))
            }
        }
        waitForIdle()
        val m2 = modulePx(linear = false)
        val m1 = modulePx(linear = true)
        assertSamePixels(qr.toImageBitmap(m2).argb(), onNodeWithTag("qr").captureToImage().argb(), 29 * m2, "qr")
        assertSamePixels(
            ean13.toImageBitmap(m1, branded).argb(),
            onNodeWithTag("ean").captureToImage().argb(),
            113 * m1,
            "ean",
        )
        assertSamePixels(qr.toImageBitmap(m2, branded).argb(), onNodeWithTag("painter").captureToImage().argb(), 29 * m2, "painter")
    }

    @Test
    fun visionReadsTheComposable() = runComposeUiTest {
        if (!VisionOracle.availableOrSkip()) return@runComposeUiTest
        setContent {
            Column {
                BarcodeImage(qr, null, Modifier.testTag("qr").size(150.dp, 110.dp))
                BarcodeImage(ean13, null, Modifier.testTag("ean").size(350.dp, 100.dp))
            }
        }
        waitForIdle()
        RenderedImageVision.assertDecodes(onNodeWithTag("qr").captureToImage(), qr, KnownSymbols.QR_ABCDEF_TEXT, "BarcodeImage QR")
        RenderedImageVision.assertDecodes(onNodeWithTag("ean").captureToImage(), ean13, KnownSymbols.EAN_13_TEXT, "BarcodeImage EAN-13")
    }

    @Test
    fun matrixOverloadIsTheSameAsASuccessfulContentsOverload() = runComposeUiTest {
        // Guards the delegation: both overloads end in the same drawing.
        val matrix: BarcodeMatrix = qr
        setContent {
            Column {
                BarcodeImage(matrix, null, Modifier.testTag("direct"))
                EncodingBarcodeImage("x", BarcodeFormat.QR_CODE, null, Modifier.testTag("encoded"), encoder = { _, _, _ -> BarcodeEncodingResult.Success(matrix) })
            }
        }
        waitForIdle()
        assertEquals(sizeOf("direct"), sizeOf("encoded"))
        val direct = onNodeWithTag("direct").captureToImage()
        assertSamePixels(direct.argb(), onNodeWithTag("encoded").captureToImage().argb(), direct.width, "overloads")
        assertTrue(direct.width > 0)
    }
}
