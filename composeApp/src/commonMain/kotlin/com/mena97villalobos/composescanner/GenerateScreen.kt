package com.mena97villalobos.composescanner

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mena97villalobos.scanner.AztecOptions
import com.mena97villalobos.scanner.BarcodeEncodingError
import com.mena97villalobos.scanner.BarcodeEncodingResult
import com.mena97villalobos.scanner.BarcodeFormat
import com.mena97villalobos.scanner.BarcodeImage
import com.mena97villalobos.scanner.BarcodeMatrix
import com.mena97villalobos.scanner.BarcodeOptions
import com.mena97villalobos.scanner.Code128CodeSet
import com.mena97villalobos.scanner.Code128Options
import com.mena97villalobos.scanner.Code39Options
import com.mena97villalobos.scanner.DataMatrixOptions
import com.mena97villalobos.scanner.DataMatrixShape
import com.mena97villalobos.scanner.Pdf417Options
import com.mena97villalobos.scanner.QrCodeOptions
import com.mena97villalobos.scanner.QrErrorCorrection
import com.mena97villalobos.scanner.encodeBarcode
import com.mena97villalobos.scanner.toPng
import com.mena97villalobos.scanner.toSvg
import kotlin.math.roundToInt

/**
 * Everything the Generate tab edits.
 *
 * [App] owns it rather than [GenerateScreen], for two reasons: the contents and options survive a
 * trip to the Scan tab (whose scanner must leave composition to release the camera), and
 * "Show as barcode" can fill it in before the Generate tab is composed, so the tab never shows the
 * previous contents for a frame.
 */
@Stable
internal class GeneratorState(
    format: BarcodeFormat = BarcodeFormat.QR_CODE,
    contents: String = demoSample(format),
) {
    /** The format being generated. Change it with [selectFormat] or [prefill]. */
    var format: BarcodeFormat by mutableStateOf(format)
        private set

    /** The text in the contents field. */
    var contents: String by mutableStateOf(contents)

    /** QR error-correction level (segmented buttons). */
    var qrErrorCorrection: QrErrorCorrection by mutableStateOf(QrCodeOptions.Default.errorCorrection)

    /** Data Matrix shape (segmented buttons). */
    var dataMatrixShape: DataMatrixShape by mutableStateOf(DataMatrixOptions.Default.shape)

    /** Aztec error-correction percentage, 5..95 (slider). */
    var aztecErrorCorrectionPercent: Int by mutableIntStateOf(AztecOptions.Default.errorCorrectionPercent)

    /** PDF417 error-correction level 0..8, or `null` for the automatic ISO recommendation (slider). */
    var pdf417ErrorCorrectionLevel: Int? by mutableStateOf(Pdf417Options.Default.errorCorrectionLevel)

    /** Compact (truncated) PDF417 (switch). */
    var pdf417Compact: Boolean by mutableStateOf(Pdf417Options.Default.compact)

    /** Code 128 code set (chips). */
    var code128CodeSet: Code128CodeSet by mutableStateOf(Code128Options.Default.codeSet)

    /** Code 39 Full ASCII (switch). */
    var code39FullAscii: Boolean by mutableStateOf(Code39Options.Default.fullAscii)

    /** Code 39 mod-43 check character (switch). */
    var code39CheckDigit: Boolean by mutableStateOf(Code39Options.Default.checkDigit)

    /**
     * The options the controls describe. Each read allocates a new instance, but an equal one, so
     * [BarcodeImage] does not re-encode on recomposition.
     */
    val options: BarcodeOptions
        get() = BarcodeOptions(
            qrCode = QrCodeOptions(errorCorrection = qrErrorCorrection),
            dataMatrix = DataMatrixOptions(shape = dataMatrixShape),
            aztec = AztecOptions(errorCorrectionPercent = aztecErrorCorrectionPercent),
            pdf417 = Pdf417Options(errorCorrectionLevel = pdf417ErrorCorrectionLevel, compact = pdf417Compact),
            code128 = Code128Options(codeSet = code128CodeSet),
            code39 = Code39Options(fullAscii = code39FullAscii, checkDigit = code39CheckDigit),
        )

    /**
     * Switches to [newFormat]. Contents that are empty or still one of the demo samples follow the
     * format, so the preview keeps showing a valid symbol; anything typed or scanned is kept. The
     * Unicode sample is also kept when moving between 2-D formats.
     */
    fun selectFormat(newFormat: BarcodeFormat) {
        val keepUnicodeSample = contents == UNICODE_SAMPLE && newFormat.is2D
        if (contents.isEmpty() || (isDemoSample(contents) && !keepUnicodeSample)) {
            contents = demoSample(newFormat)
        }
        format = newFormat
    }

    /**
     * Shows [scannedContents] as a [scannedFormat] symbol ("Show as barcode" on the Scan tab).
     * [BarcodeFormat.UNKNOWN] cannot be generated, so it is ignored.
     *
     * Every option goes back to its `Default` first, as in `BarcodeImage(result.rawValue, result.format)`.
     * Options left over from earlier edits could change what the symbol reads as (Code 39 Full ASCII
     * or check digit), reject the scanned text (a forced Code 128 code set) or make it too long (a
     * high QR error-correction level), so the other phone would not read back what this one scanned.
     */
    fun prefill(scannedContents: String, scannedFormat: BarcodeFormat) {
        if (scannedFormat !in BarcodeFormat.allFormats) return
        resetOptions()
        contents = scannedContents
        format = scannedFormat
    }

    private fun resetOptions() {
        qrErrorCorrection = QrCodeOptions.Default.errorCorrection
        dataMatrixShape = DataMatrixOptions.Default.shape
        aztecErrorCorrectionPercent = AztecOptions.Default.errorCorrectionPercent
        pdf417ErrorCorrectionLevel = Pdf417Options.Default.errorCorrectionLevel
        pdf417Compact = Pdf417Options.Default.compact
        code128CodeSet = Code128Options.Default.codeSet
        code39FullAscii = Code39Options.Default.fullAscii
        code39CheckDigit = Code39Options.Default.checkDigit
    }

    /** Holds [Saver]. */
    companion object {
        /**
         * Saves the state as strings, integers and booleans (enums by name, an automatic PDF417
         * level as -1), so it survives an Android configuration change.
         */
        val Saver: Saver<GeneratorState, Any> = listSaver(
            save = { state ->
                listOf(
                    state.format.name,
                    state.contents,
                    state.qrErrorCorrection.name,
                    state.dataMatrixShape.name,
                    state.aztecErrorCorrectionPercent,
                    state.pdf417ErrorCorrectionLevel ?: -1,
                    state.pdf417Compact,
                    state.code128CodeSet.name,
                    state.code39FullAscii,
                    state.code39CheckDigit,
                )
            },
            restore = { saved ->
                GeneratorState(
                    format = enumByName(saved[0], BarcodeFormat.QR_CODE),
                    contents = saved[1] as? String ?: "",
                ).apply {
                    qrErrorCorrection = enumByName(saved[2], qrErrorCorrection)
                    dataMatrixShape = enumByName(saved[3], dataMatrixShape)
                    aztecErrorCorrectionPercent = saved[4] as? Int ?: aztecErrorCorrectionPercent
                    pdf417ErrorCorrectionLevel = (saved[5] as? Int)?.takeIf { it >= 0 }
                    pdf417Compact = saved[6] as? Boolean ?: pdf417Compact
                    code128CodeSet = enumByName(saved[7], code128CodeSet)
                    code39FullAscii = saved[8] as? Boolean ?: code39FullAscii
                    code39CheckDigit = saved[9] as? Boolean ?: code39CheckDigit
                }
            },
        )

        private inline fun <reified E : Enum<E>> enumByName(name: Any?, fallback: E): E =
            enumValues<E>().firstOrNull { it.name == name } ?: fallback
    }
}

/**
 * The Generate tab, top to bottom: format picker, contents field with sample chips, the selected
 * format's options, a live preview on a white card, and an info line. No camera is involved, so it
 * works on the Android emulator and the iOS Simulator.
 *
 * @param state what the tab edits; owned by [App].
 * @param modifier applied to the scrolling column.
 */
@Composable
internal fun GenerateScreen(state: GeneratorState, modifier: Modifier = Modifier) {
    val format = state.format
    val contents = state.contents
    val options = state.options
    // A second encode, separate from the one BarcodeImage memoises, for the contents field's error
    // state, the preview's size and the info line.
    val result = remember(contents, format, options) { encodeBarcode(contents, format, options) }
    val focusManager = LocalFocusManager.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        FormatPicker(
            selected = format,
            // Picking a format ends editing: otherwise the new keyboard type re-opens the keyboard over the preview.
            onSelect = { focusManager.clearFocus(); state.selectFormat(it) },
        )
        ContentsInput(state, (result as? BarcodeEncodingResult.Failure)?.error, options)
        FormatOptions(state)
        BarcodePreview(
            contents = contents,
            format = format,
            options = options,
            matrix = (result as? BarcodeEncodingResult.Success)?.matrix,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        if (result is BarcodeEncodingResult.Success) {
            val info = remember(result.matrix, contents) { describeSymbol(result.matrix, contents) }
            Text(
                text = info,
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Two labelled rows of chips, "2-D" and "Linear", instead of a dropdown whose API churns between Material3 alphas. */
@Composable
private fun FormatPicker(selected: BarcodeFormat, onSelect: (BarcodeFormat) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FormatGroup(title = "2-D", formats = BarcodeFormat.all2D, selected = selected, onSelect = onSelect)
        FormatGroup(title = "Linear", formats = BarcodeFormat.all1D, selected = selected, onSelect = onSelect)
    }
}

@Composable
private fun FormatGroup(
    title: String,
    formats: List<BarcodeFormat>,
    selected: BarcodeFormat,
    onSelect: (BarcodeFormat) -> Unit,
) {
    Text(title, style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        formats.forEach { format ->
            FilterChip(
                selected = format == selected,
                onClick = { onSelect(format) },
                label = { Text(format.displayName) },
            )
        }
    }
}

/**
 * The contents field and the sample chips. The field is in error only for errors about the
 * contents ([isContentError]); otherwise its supporting text is the format's input hint.
 */
@Composable
private fun ContentsInput(state: GeneratorState, error: BarcodeEncodingError?, options: BarcodeOptions) {
    val format = state.format
    val contentError = error?.takeIf { it.isContentError }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
            value = state.contents,
            onValueChange = { state.contents = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Contents") },
            supportingText = {
                Text(contentError?.let { generationErrorText(it, state.contents, options) } ?: inputHint(format, options))
            },
            isError = contentError != null,
            keyboardOptions = KeyboardOptions(
                capitalization = if (format == BarcodeFormat.CODE_39 && !options.code39.fullAscii) {
                    KeyboardCapitalization.Characters
                } else {
                    KeyboardCapitalization.None
                },
                autoCorrectEnabled = false,
                keyboardType = if (format.takesDigitsOnly) KeyboardType.Number else KeyboardType.Text,
            ),
            singleLine = !format.is2D,
            maxLines = if (format.is2D) 4 else 1,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(onClick = { state.contents = demoSample(format) }, label = { Text("Use sample") })
            if (format.is2D) {
                AssistChip(onClick = { state.contents = UNICODE_SAMPLE }, label = { Text("Unicode sample") })
            }
        }
    }
}

/** The controls for the selected format's options. EAN/UPC, Code 93, Codabar and ITF have none. */
@Composable
private fun FormatOptions(state: GeneratorState) {
    when (state.format) {
        BarcodeFormat.QR_CODE -> OptionGroup("Error correction") {
            SegmentedChoice(
                items = QrErrorCorrection.entries,
                selected = state.qrErrorCorrection,
                label = { it.name },
                onSelect = { state.qrErrorCorrection = it },
            )
        }
        BarcodeFormat.DATA_MATRIX -> OptionGroup("Shape") {
            SegmentedChoice(
                items = DataMatrixShape.entries,
                selected = state.dataMatrixShape,
                label = {
                    when (it) {
                        DataMatrixShape.SQUARE -> "Square"
                        DataMatrixShape.RECTANGLE -> "Rectangle"
                        DataMatrixShape.ANY -> "Any"
                    }
                },
                onSelect = { state.dataMatrixShape = it },
            )
        }
        BarcodeFormat.AZTEC -> {
            val percentText = "${state.aztecErrorCorrectionPercent} %"
            OptionGroup("Error correction: $percentText") {
                // Continuous, then rounded: 90 discrete steps would draw 89 tick marks.
                Slider(
                    value = state.aztecErrorCorrectionPercent.toFloat(),
                    onValueChange = { state.aztecErrorCorrectionPercent = it.roundToInt() },
                    modifier = Modifier.sliderLabel("Aztec error correction", percentText),
                    valueRange = 5f..95f,
                )
            }
        }
        BarcodeFormat.PDF_417 -> {
            val levelText = state.pdf417ErrorCorrectionLevel?.toString() ?: "Auto"
            OptionGroup("Error correction level: $levelText") {
                // Position 0 is Auto; positions 1..9 are levels 0..8.
                Slider(
                    value = (state.pdf417ErrorCorrectionLevel?.plus(1) ?: 0).toFloat(),
                    onValueChange = { position ->
                        state.pdf417ErrorCorrectionLevel = position.roundToInt().takeIf { it > 0 }?.minus(1)
                    },
                    modifier = Modifier.sliderLabel("PDF417 error correction level", levelText),
                    valueRange = 0f..9f,
                    steps = 8,
                )
            }
            SwitchRow("Compact", checked = state.pdf417Compact, onCheckedChange = { state.pdf417Compact = it })
        }
        BarcodeFormat.CODE_128 -> OptionGroup("Code set") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Code128CodeSet.entries.forEach { codeSet ->
                    FilterChip(
                        selected = codeSet == state.code128CodeSet,
                        onClick = { state.code128CodeSet = codeSet },
                        label = { Text(if (codeSet == Code128CodeSet.AUTO) "Auto" else codeSet.name) },
                    )
                }
            }
        }
        BarcodeFormat.CODE_39 -> {
            SwitchRow("Full ASCII", checked = state.code39FullAscii, onCheckedChange = { state.code39FullAscii = it })
            SwitchRow("Check digit", checked = state.code39CheckDigit, onCheckedChange = { state.code39CheckDigit = it })
        }
        else -> Unit
    }
}

@Composable
private fun OptionGroup(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        content()
    }
}

@Composable
private fun <T> SegmentedChoice(items: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        items.forEachIndexed { index, item ->
            SegmentedButton(
                selected = item == selected,
                onClick = { onSelect(item) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = items.size),
                label = { Text(label(item)) },
            )
        }
    }
}

/**
 * Names a slider for screen readers and replaces its spoken value: Material3 reads the raw position
 * ("3.0"), while the PDF417 slider's position is one more than its level and position 0 is Auto.
 * Semantics set here, at the head of the slider's modifier chain, override the slider's own.
 */
private fun Modifier.sliderLabel(label: String, value: String): Modifier = semantics {
    contentDescription = label
    stateDescription = value
}

/**
 * A labelled switch. The whole row is the toggle, so screen readers announce the label with the
 * switch state and the touch target covers the text.
 */
@Composable
private fun SwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = null)
    }
}

/**
 * The live preview. The card is always white, even in a dark theme, because many readers reject
 * inverted symbols. A 2-D card takes the symbol's aspect ratio (1:1 for QR and Aztec, wide for
 * PDF417 and rectangular Data Matrix), a linear card is 120.dp tall, and a failure gets a short
 * card for its message.
 *
 * @param matrix the symbol from [GenerateScreen]'s own encode of the same inputs, used only for
 *   sizing, or `null` when that encode failed.
 */
@Composable
private fun BarcodePreview(
    contents: String,
    format: BarcodeFormat,
    options: BarcodeOptions,
    matrix: BarcodeMatrix?,
    modifier: Modifier = Modifier,
) {
    val symbolModifier = when {
        matrix == null -> Modifier.fillMaxWidth().heightIn(min = 120.dp)
        matrix.isLinear -> Modifier.fillMaxWidth().height(120.dp)
        else -> Modifier.fillMaxWidth().aspectRatio(previewAspectRatio(matrix))
    }
    Surface(
        modifier = modifier.widthIn(max = 320.dp).fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = Color.White,
        shadowElevation = 2.dp,
    ) {
        BarcodeImage(
            contents = contents,
            format = format,
            contentDescription = "Generated ${format.name} code",
            modifier = symbolModifier,
            options = options,
            // The message never contains the contents, so it is safe to log.
            onEncodingFailed = { error -> println("Barcode demo: ${error.message}") },
            encodingFailedContent = { error ->
                Text(
                    text = generationErrorText(error, contents, options),
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            },
        )
    }
}

/**
 * Width over height of [matrix] including its recommended quiet zone, clamped to 1:4..8:1 so an
 * extreme PDF417 or Data Matrix rectangle still gets a usable card.
 */
internal fun previewAspectRatio(matrix: BarcodeMatrix): Float {
    val quietZone = matrix.quietZone
    val width = matrix.width + quietZone.left + quietZone.right
    val height = matrix.height + quietZone.top + quietZone.bottom
    return (width.toFloat() / height).coerceIn(0.25f, 8f)
}

/**
 * The info line under the preview, for example
 * "25 × 25 modules · encoded as 5901234123457 · SVG 1.4 KB · PNG 312 B". The encoded text is
 * listed only when it differs from [contents] (a computed check digit, normalised Codabar guards,
 * a Code 39 check character).
 */
internal fun describeSymbol(matrix: BarcodeMatrix, contents: String): String {
    val parts = mutableListOf<String>()
    parts += if (matrix.isLinear) "${matrix.width} modules" else "${matrix.width} × ${matrix.height} modules"
    matrix.encodedContents?.takeIf { it != contents }?.let { parts += "encoded as $it" }
    parts += "SVG ${formatByteCount(matrix.toSvg().encodeToByteArray().size)}"
    parts += "PNG ${formatByteCount(matrix.toPng().size)}"
    return parts.joinToString(" · ")
}

/** [bytes] as "312 B" below 1 KiB, otherwise as KiB with one decimal ("1.4 KB"), rounded half up. */
internal fun formatByteCount(bytes: Int): String {
    if (bytes < 1024) return "$bytes B"
    val tenths = (bytes * 10L + 512) / 1024
    return "${tenths / 10}.${tenths % 10} KB"
}
