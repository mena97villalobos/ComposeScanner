package com.mena97villalobos.scanner

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import com.mena97villalobos.scanner.encoding.render.computeBarcodeLayout
import com.mena97villalobos.scanner.encoding.render.intrinsicHeightModules
import com.mena97villalobos.scanner.encoding.render.intrinsicModulePixels
import com.mena97villalobos.scanner.encoding.render.intrinsicWidthModules
import com.mena97villalobos.scanner.encoding.render.measureBarcodeSize
import com.mena97villalobos.scanner.encoding.render.mergeDarkModules

/**
 * Encodes [contents] as a [format] symbol and draws it. Never throws.
 *
 * Encoding is synchronous and memoised on ([contents], [format], [options]), so there is no
 * placeholder frame and no flicker while the user types, and an equal but newly allocated
 * [options] does not re-encode. Very large payloads (for example a QR code near version 40) can
 * take milliseconds to encode: encode them off the main thread with [encodeBarcode] and use the
 * [BarcodeMatrix] overload instead.
 *
 * If the contents cannot be encoded, [onEncodingFailed] fires once per distinct error, on the main
 * thread after composition, and [encodingFailedContent] is drawn in the same bounds instead of the
 * symbol.
 *
 * Without a size from [modifier], a 2-D symbol measures 4.dp per module and a linear symbol 2.dp
 * per module wide by its nominal bar height (see the [BarcodeMatrix] overload).
 *
 * ### Simplest
 * ```kotlin
 * BarcodeImage(
 *     "https://github.com/mena97villalobos/ComposeScanner",
 *     BarcodeFormat.QR_CODE,
 *     contentDescription = "QR code linking to the repository",
 *     modifier = Modifier.size(240.dp),
 * )
 * ```
 *
 * ### Options and a caller-rendered failure
 * ```kotlin
 * BarcodeImage(
 *     card.number, BarcodeFormat.EAN_13, "Loyalty card",
 *     Modifier.fillMaxWidth().height(96.dp),
 *     onEncodingFailed = { analytics.log("barcode_failed", it::class.simpleName) },
 *     encodingFailedContent = { Text(stringResource(Res.string.invalid_card)) },
 * )
 * ```
 *
 * ### Scan, then show it again
 * ```kotlin
 * BarcodeImage(result.rawValue, result.format, contentDescription = "Scanned ${result.format}")
 * ```
 *
 * @param contents the text to encode. See [encodeBarcode] for the rules per format.
 * @param format the symbology to generate.
 * @param contentDescription what the symbol is for (for example "Boarding pass barcode"), for
 *   accessibility services, or `null` if it is decorative. The payload is never used as a default
 *   description because it may be a secret.
 * @param modifier modifier applied to the symbol, or to the failure content.
 * @param options character-set and per-format settings.
 * @param style colours, quiet zone and pixel scaling.
 * @param onEncodingFailed called on the main thread, once per distinct error, when [contents]
 *   cannot be encoded.
 * @param encodingFailedContent drawn instead of the symbol when [contents] cannot be encoded.
 *   Override it with localized, themed UI; the default is an unlocalized English message intended
 *   only as a development placeholder.
 */
@Composable
fun BarcodeImage(
    contents: String,
    format: BarcodeFormat,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    options: BarcodeOptions = BarcodeOptions.Default,
    style: BarcodeStyle = BarcodeStyle.Default,
    onEncodingFailed: (error: BarcodeEncodingError) -> Unit = {},
    encodingFailedContent: @Composable (error: BarcodeEncodingError) -> Unit = {
        DefaultEncodingFailedContent(it)
    },
) {
    EncodingBarcodeImage(
        contents = contents,
        format = format,
        contentDescription = contentDescription,
        modifier = modifier,
        options = options,
        style = style,
        onEncodingFailed = onEncodingFailed,
        encoder = ::encodeBarcode,
        encodingFailedContent = encodingFailedContent,
    )
}

/**
 * The body of the contents overload of [BarcodeImage], with the [encoder] injectable. Tests pass
 * a counting encoder to prove that an equal, newly allocated [options] does not re-encode, without
 * any global counter. [encoder] is not a key: the result is memoised on ([contents], [format],
 * [options]) only.
 */
@Composable
internal fun EncodingBarcodeImage(
    contents: String,
    format: BarcodeFormat,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    options: BarcodeOptions = BarcodeOptions.Default,
    style: BarcodeStyle = BarcodeStyle.Default,
    onEncodingFailed: (error: BarcodeEncodingError) -> Unit = {},
    encoder: (String, BarcodeFormat, BarcodeOptions) -> BarcodeEncodingResult = ::encodeBarcode,
    encodingFailedContent: @Composable (error: BarcodeEncodingError) -> Unit = {
        DefaultEncodingFailedContent(it)
    },
) {
    val result = remember(contents, format, options) { encoder(contents, format, options) }
    val onFailed by rememberUpdatedState(onEncodingFailed)
    // Keyed on the result, which is a data class: a new but equal Failure does not fire again.
    LaunchedEffect(result) {
        (result as? BarcodeEncodingResult.Failure)?.let { onFailed(it.error) }
    }
    when (result) {
        is BarcodeEncodingResult.Success ->
            BarcodeImage(result.matrix, contentDescription, modifier, style)
        is BarcodeEncodingResult.Failure ->
            Box(modifier, contentAlignment = Alignment.Center) { encodingFailedContent(result.error) }
    }
}

/**
 * Draws an already-encoded [matrix], for example one produced in a ViewModel on
 * `Dispatchers.Default`. Cannot fail.
 *
 * ```kotlin
 * val matrix = withContext(Dispatchers.Default) {
 *     encodeBarcode(payload, BarcodeFormat.PDF_417,
 *         BarcodeOptions(pdf417 = Pdf417Options(errorCorrectionLevel = 5, dataColumns = 6))).getOrNull()
 * }
 * matrix?.let { BarcodeImage(it, contentDescription = "Boarding pass") }
 * ```
 *
 * Without a size from [modifier], a 2-D symbol measures 4.dp per module and a linear symbol 2.dp
 * per module wide by its nominal bar height, quiet zone included (the module size is rounded to
 * whole pixels, so the symbol is pixel-exact at that size). An axis that the modifier leaves
 * unconstrained takes this intrinsic size. When an incoming maximum is smaller, a 2-D symbol shrinks
 * keeping its aspect ratio, like an `Image`; a linear symbol, whose bars stretch to any height,
 * shrinks only along the limited axis, so `Modifier.height(96.dp)` never narrows it. The symbol is
 * drawn with [drawBarcode] and never mirrored in a right-to-left layout; the drawing is cached
 * until the size, [matrix] or [style] changes.
 *
 * @param matrix the symbol to draw.
 * @param contentDescription what the symbol is for, for accessibility services, or `null` if it is
 *   decorative. When non-null the node has [Role.Image].
 * @param modifier modifier applied to the symbol.
 * @param style colours, quiet zone and pixel scaling.
 */
@Composable
fun BarcodeImage(
    matrix: BarcodeMatrix,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    style: BarcodeStyle = BarcodeStyle.Default,
) {
    val semantics = if (contentDescription != null) {
        Modifier.semantics {
            this.contentDescription = contentDescription
            role = Role.Image
        }
    } else {
        Modifier
    }
    val rects = remember(matrix) { mergeDarkModules(matrix) }
    val measurePolicy = remember(matrix, style) { BarcodeMeasurePolicy(matrix, style) }
    Layout(
        modifier = modifier
            .then(semantics)
            .drawWithCache {
                val layout = computeBarcodeLayout(matrix, style, 0f, 0f, size.width, size.height)
                val path = barcodePath(layout, rects)
                onDrawBehind { drawBarcodeLayout(layout, path, style) }
            },
        measurePolicy = measurePolicy,
    )
}

/**
 * Sizes [BarcodeImage]: the intrinsic size (4.dp or 2.dp per module, rounded to whole pixels) on
 * every axis the constraints allow, via [measureBarcodeSize] (uniform shrink for 2-D, per-axis for
 * linear symbols). Also answers intrinsic measurements (an unbounded query passes
 * [Constraints.Infinity]), so `IntrinsicSize.Min`/`Max` parents see the same size.
 */
internal class BarcodeMeasurePolicy(matrix: BarcodeMatrix, style: BarcodeStyle) : MeasurePolicy {
    private val widthModules: Long = intrinsicWidthModules(matrix, style)
    private val heightModules: Long = intrinsicHeightModules(matrix, style)
    private val moduleSize: Dp = defaultModuleSize(matrix)
    private val linear: Boolean = matrix.isLinear

    private fun Density.barcodeSize(minWidth: Int, maxWidth: Int, minHeight: Int, maxHeight: Int): IntSize {
        val modulePx = intrinsicModulePixels(moduleSize.toPx())
        return measureBarcodeSize(widthModules * modulePx, heightModules * modulePx, minWidth, maxWidth, minHeight, maxHeight, linear)
    }

    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val size = barcodeSize(constraints.minWidth, constraints.maxWidth, constraints.minHeight, constraints.maxHeight)
        return layout(size.width, size.height) {}
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        barcodeSize(0, Constraints.Infinity, 0, height).width

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        barcodeSize(0, Constraints.Infinity, 0, height).width

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        barcodeSize(0, width, 0, Constraints.Infinity).height

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        barcodeSize(0, width, 0, Constraints.Infinity).height
}

/**
 * The default `encodingFailedContent` of [BarcodeImage]: a centred, unlocalized English message
 * intended only as a development placeholder, like `DefaultCameraUnavailableContent`.
 */
@Composable
internal fun DefaultEncodingFailedContent(error: BarcodeEncodingError) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        BasicText("Cannot encode ${error.format.name}: ${error.message}")
    }
}
