package com.mena97villalobos.scanner

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.delay

private data class ActiveDetection(val result: BarcodeResult, val lastSeen: TimeMark)

/** Mutable placement record used during collision resolution. */
internal data class TooltipPlacement(val key: String, var x: Float, var y: Float)

private val TooltipBackground = Color(0xDD101827)
private val TooltipBorder = Color(0xFF38BDF8)
private val TooltipFormatColor = Color(0xFF38BDF8)
private val TooltipValueColor = Color.White
private val TooltipWidth = 180.dp

// The tooltip's two text rows are sized in sp, so its real height tracks the user's font-scale
// setting. Deriving the placement height from the same sp values (rather than a fixed dp guess)
// keeps tooltips correctly positioned and unclipped at accessibility font sizes.
private val TooltipFormatFontSize = 10.sp
private val TooltipValueFontSize = 14.sp
private const val TooltipLineHeightFactor = 1.4f
private val TooltipVerticalPadding = 6.dp
private val TooltipMargin = 8.dp
private val TooltipAboveOffset = 10.dp

/**
 * Displays a live camera viewfinder that scans for barcodes and QR codes.
 *
 * A floating tooltip is rendered over every barcode that is currently visible in the frame,
 * showing its format label and decoded value. Tapping a tooltip:
 * 1. Fires [onBarcodeSelected] with the corresponding [BarcodeResult].
 * 2. Clears all tooltips.
 *
 * The caller is responsible for removing or hiding this composable after a selection is made
 * (e.g. by toggling a `showScanner` state flag). When the composable leaves composition the
 * camera is released on both platforms — the capture session is stopped on iOS and the CameraX
 * use cases are unbound on Android — so the camera indicator turns off and no battery is burned
 * decoding frames nobody consumes.
 *
 * Tooltips auto-expire roughly **2 seconds** after the barcode leaves the frame, so transient
 * detections clean up without any extra bookkeeping from the caller.
 *
 * Multiple barcodes visible at the same time each receive their own independent tooltip, and
 * overlapping tooltips are pushed apart so every decoded value stays readable.
 *
 * Camera permission is requested automatically on first composition on both platforms, and the
 * current grant is re-checked whenever the host application returns to the foreground — a user
 * who grants access in system settings and comes back sees the viewfinder immediately. If the
 * camera cannot be shown, [onCameraUnavailable] fires and [cameraUnavailableContent] is rendered
 * in place of the viewfinder.
 *
 * ### Basic usage
 * ```kotlin
 * var showScanner by remember { mutableStateOf(true) }
 *
 * if (showScanner) {
 *     BarcodeScanner(
 *         modifier = Modifier.fillMaxSize(),
 *         onBarcodeSelected = { result ->
 *             println("Scanned: ${result.rawValue} (${result.format})")
 *             showScanner = false
 *         }
 *     )
 * }
 * ```
 *
 * ### Filtering formats
 * ```kotlin
 * BarcodeScanner(
 *     formats = BarcodeFormat.all2D,   // QR, Aztec, Data Matrix, PDF-417 only
 *     onBarcodeSelected = { result -> … }
 * )
 * ```
 *
 * ### Handling a denied camera
 * ```kotlin
 * BarcodeScanner(
 *     onCameraUnavailable = { reason, _ -> analytics.log("camera_unavailable", reason.name) },
 *     cameraUnavailableContent = { reason -> MyLocalizedCameraError(reason) },
 *     onBarcodeSelected = { result -> … }
 * )
 * ```
 *
 * @param modifier Modifier applied to the scanner container. Usually [Modifier.fillMaxSize].
 * @param formats The set of barcode symbologies to detect. Defaults to [BarcodeFormat.allFormats].
 *   Narrowing this list can improve detection speed on some platforms. [BarcodeFormat.UNKNOWN] is
 *   ignored if present, and an empty list is treated as [BarcodeFormat.allFormats] on both
 *   platforms rather than silently disabling detection. Changing this value rebuilds the capture
 *   pipeline, so a new filter takes effect immediately instead of being ignored.
 * @param onCameraUnavailable Called on the main thread when the viewfinder cannot be shown.
 *   Receives the [CameraUnavailableReason] and, where the platform provides one, the underlying
 *   cause.
 * @param cameraUnavailableContent Rendered in place of the viewfinder when the camera is
 *   unavailable. Override this to supply localized, themed UI; the default is an unlocalized
 *   English message intended only as a development placeholder.
 * @param onBarcodeSelected Called on the main thread when the user taps a detected barcode tooltip.
 */
@Composable
fun BarcodeScanner(
    modifier: Modifier = Modifier,
    formats: List<BarcodeFormat> = BarcodeFormat.allFormats,
    onCameraUnavailable: (reason: CameraUnavailableReason, cause: Throwable?) -> Unit = { _, _ -> },
    cameraUnavailableContent: @Composable (reason: CameraUnavailableReason) -> Unit = {
        DefaultCameraUnavailableContent(it)
    },
    onBarcodeSelected: (BarcodeResult) -> Unit
) {
    val onBarcodeSelectedState = rememberUpdatedState(onBarcodeSelected)
    val activeDetections = remember { mutableStateMapOf<String, ActiveDetection>() }
    val effectiveFormats = remember(formats) { normalizeFormats(formats) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(500)
            val expired = activeDetections.entries
                .filter { it.value.lastSeen.elapsedNow() > 2.seconds }
                .map { it.key }
            expired.forEach { activeDetections.remove(it) }
        }
    }

    BoxWithConstraints(modifier = modifier) {
        val density = LocalDensity.current
        val maxWidthPx = constraints.maxWidth.toFloat()
        val maxHeightPx = constraints.maxHeight.toFloat()

        PlatformBarcodeScanner(
            modifier = Modifier.fillMaxSize(),
            formats = effectiveFormats,
            onBarcodeDetected = { result ->
                activeDetections[result.rawValue] = ActiveDetection(
                    result = result,
                    lastSeen = TimeSource.Monotonic.markNow()
                )
            },
            onCameraUnavailable = onCameraUnavailable,
            cameraUnavailableContent = cameraUnavailableContent
        )

        val tooltipWidthPx = remember(density) { with(density) { TooltipWidth.toPx() } }
        val tooltipHeightPx = remember(density) {
            with(density) {
                (TooltipFormatFontSize.toPx() + TooltipValueFontSize.toPx()) * TooltipLineHeightFactor +
                    TooltipVerticalPadding.toPx() * 2
            }
        }
        val marginPx = remember(density) { with(density) { TooltipMargin.toPx() } }
        val aboveOffsetPx = remember(density) { with(density) { TooltipAboveOffset.toPx() } }

        // A container too small to hold one tooltip plus its margins has no valid placement, and
        // computing one would produce an inverted clamp range. Render the viewfinder alone.
        val fitsTooltip = maxWidthPx >= tooltipWidthPx + marginPx * 2 &&
            maxHeightPx >= tooltipHeightPx + marginPx * 2

        if (fitsTooltip) {
            // Compute the unclamped ideal position for each tooltip (centred above its barcode).
            val initialPlacements = activeDetections.entries.map { (rawValue, detection) ->
                val pos = detection.result.bounds ?: BarcodeRect(0.5f, 0.5f)
                val x = (pos.centerX * maxWidthPx - tooltipWidthPx / 2)
                    .clampWithin(marginPx, maxWidthPx - tooltipWidthPx - marginPx)
                val y = (pos.centerY * maxHeightPx - tooltipHeightPx - aboveOffsetPx)
                    .clampWithin(marginPx, maxHeightPx - tooltipHeightPx - marginPx)
                TooltipPlacement(key = rawValue, x = x, y = y)
            }

            val resolvedPlacements = resolveCollisions(
                placements = initialPlacements,
                widthPx = tooltipWidthPx,
                heightPx = tooltipHeightPx,
                containerWidthPx = maxWidthPx,
                containerHeightPx = maxHeightPx
            )

            resolvedPlacements.forEach { placement ->
                val detection = activeDetections[placement.key] ?: return@forEach
                key(placement.key) {
                    BarcodeTooltip(
                        result = detection.result,
                        modifier = Modifier.absoluteOffset(
                            x = with(density) { placement.x.toDp() },
                            y = with(density) { placement.y.toDp() }
                        ),
                        onClick = {
                            onBarcodeSelectedState.value(detection.result)
                            activeDetections.clear()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun BarcodeTooltip(
    result: BarcodeResult,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .width(TooltipWidth)
            .clickable(onClick = onClick)
            .background(color = TooltipBackground, shape = shape)
            .border(width = 1.dp, color = TooltipBorder, shape = shape)
            .padding(horizontal = 10.dp, vertical = TooltipVerticalPadding)
    ) {
        Column {
            BasicText(
                text = result.format.name,
                style = TextStyle(color = TooltipFormatColor, fontSize = TooltipFormatFontSize)
            )
            BasicText(
                text = result.rawValue,
                style = TextStyle(
                    color = TooltipValueColor,
                    fontSize = TooltipValueFontSize,
                    fontWeight = FontWeight.SemiBold
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Unlocalized placeholder shown when the camera cannot be displayed and the caller supplied no
 * `cameraUnavailableContent`. Production apps should override that slot with localized UI.
 */
@Composable
internal fun DefaultCameraUnavailableContent(reason: CameraUnavailableReason) {
    val message = when (reason) {
        CameraUnavailableReason.PERMISSION_DENIED -> "Camera permission required"
        CameraUnavailableReason.NO_CAMERA -> "No camera available"
        CameraUnavailableReason.INITIALIZATION_FAILED -> "Camera unavailable"
    }
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        BasicText(message)
    }
}

@Composable
internal expect fun PlatformBarcodeScanner(
    modifier: Modifier,
    formats: List<BarcodeFormat>,
    onBarcodeDetected: (BarcodeResult) -> Unit,
    onCameraUnavailable: (reason: CameraUnavailableReason, cause: Throwable?) -> Unit,
    cameraUnavailableContent: @Composable (reason: CameraUnavailableReason) -> Unit
)

/**
 * Normalizes a caller-supplied format filter into the list the platform layers actually receive:
 * [BarcodeFormat.UNKNOWN] is dropped (it is an output-only value that no platform accepts as a
 * filter) and an empty result falls back to every supported format. Without this, an empty list
 * meant "scan everything" on Android and "scan nothing" on iOS.
 */
internal fun normalizeFormats(formats: List<BarcodeFormat>): List<BarcodeFormat> {
    val filtered = formats.filter { it != BarcodeFormat.UNKNOWN }.distinct()
    return filtered.ifEmpty { BarcodeFormat.allFormats }
}

/**
 * Clamps to `[min, max]`, degrading to [min] on an inverted range instead of throwing.
 *
 * `Float.coerceIn` throws `IllegalArgumentException` when `min > max`, which happens whenever the
 * container is too small to hold a tooltip plus its margins. The caller guards the common case,
 * but collision resolution can still transiently produce a degenerate range, and a layout quirk
 * must never crash the host application.
 */
internal fun Float.clampWithin(min: Float, max: Float): Float =
    if (max <= min) min else this.coerceIn(min, max)

/**
 * Iteratively pushes overlapping tooltip rectangles apart until none intersect or
 * [maxIterations] is reached. Each pass resolves every overlapping pair by shifting
 * both participants equally along the axis with the smaller overlap, then clamps them
 * back within the container. Exits early when a pass produces no overlaps.
 */
internal fun resolveCollisions(
    placements: List<TooltipPlacement>,
    widthPx: Float,
    heightPx: Float,
    containerWidthPx: Float,
    containerHeightPx: Float,
    maxIterations: Int = 15
): List<TooltipPlacement> {
    if (placements.size <= 1) return placements
    val rects = placements.map { it.copy() }
    // 4 px breathing room so tooltips don't sit flush against each other.
    val gap = 4f
    val maxX = containerWidthPx - widthPx
    val maxY = containerHeightPx - heightPx

    repeat(maxIterations) {
        var anyOverlap = false
        for (i in rects.indices) {
            for (j in i + 1 until rects.size) {
                val a = rects[i]
                val b = rects[j]
                val dx = b.x - a.x
                val dy = b.y - a.y
                val overlapX = widthPx + gap - abs(dx)
                val overlapY = heightPx + gap - abs(dy)
                if (overlapX <= 0 || overlapY <= 0) continue

                anyOverlap = true
                // Resolve along the axis that requires the smaller shift.
                if (overlapX < overlapY) {
                    val shift = overlapX / 2
                    if (dx >= 0) { a.x -= shift; b.x += shift } else { a.x += shift; b.x -= shift }
                } else {
                    val shift = overlapY / 2
                    if (dy >= 0) { a.y -= shift; b.y += shift } else { a.y += shift; b.y -= shift }
                }
                a.x = a.x.clampWithin(0f, maxX)
                a.y = a.y.clampWithin(0f, maxY)
                b.x = b.x.clampWithin(0f, maxX)
                b.y = b.y.clampWithin(0f, maxY)
            }
        }
        if (!anyOverlap) return rects
    }
    return rects
}
