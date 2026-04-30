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

// Mutable placement record used during collision resolution.
private data class TooltipPlacement(val key: String, var x: Float, var y: Float)

private val TooltipBackground = Color(0xDD101827)
private val TooltipBorder = Color(0xFF38BDF8)
private val TooltipFormatColor = Color(0xFF38BDF8)
private val TooltipValueColor = Color.White
private val TooltipWidth = 180.dp
private val TooltipEstimatedHeight = 56.dp

/**
 * Displays a live camera viewfinder that scans for barcodes and QR codes.
 *
 * A floating tooltip is rendered over every barcode that is currently visible in the frame,
 * showing its format label and decoded value. Tapping a tooltip:
 * 1. Fires [onBarcodeSelected] with the corresponding [BarcodeResult].
 * 2. Clears all tooltips.
 *
 * The caller is responsible for removing or hiding this composable after a selection is made
 * (e.g. by toggling a `showScanner` state flag).
 *
 * Tooltips auto-expire roughly **2 seconds** after the barcode leaves the frame, so transient
 * detections clean up without any extra bookkeeping from the caller.
 *
 * Multiple barcodes visible at the same time each receive their own independent tooltip.
 *
 * Camera permission is requested automatically on first composition. If the user denies it,
 * a plain text message is shown in place of the viewfinder.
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
 * @param modifier Modifier applied to the scanner container. Usually [Modifier.fillMaxSize].
 * @param formats The set of barcode symbologies to detect. Defaults to [BarcodeFormat.allFormats].
 *   Narrowing this list can improve detection speed on some platforms.
 * @param onBarcodeSelected Called on the main thread when the user taps a detected barcode tooltip.
 */
@Composable
fun BarcodeScanner(
    modifier: Modifier = Modifier,
    formats: List<BarcodeFormat> = BarcodeFormat.allFormats,
    onBarcodeSelected: (BarcodeResult) -> Unit
) {
    val onBarcodeSelectedState = rememberUpdatedState(onBarcodeSelected)
    val activeDetections = remember { mutableStateMapOf<String, ActiveDetection>() }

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
            formats = formats,
            onBarcodeDetected = { result ->
                activeDetections[result.rawValue] = ActiveDetection(
                    result = result,
                    lastSeen = TimeSource.Monotonic.markNow()
                )
            }
        )

        val tooltipWidthPx = remember(density) { with(density) { TooltipWidth.toPx() } }
        val tooltipHeightPx = remember(density) { with(density) { TooltipEstimatedHeight.toPx() } }
        val marginPx = remember(density) { with(density) { 8.dp.toPx() } }
        val aboveOffsetPx = remember(density) { with(density) { 10.dp.toPx() } }

        // Compute the unclamped ideal position for each tooltip (centred above its barcode).
        val initialPlacements = activeDetections.entries.map { (rawValue, detection) ->
            val pos = detection.result.bounds ?: BarcodeRect(0.5f, 0.5f)
            val x = (pos.centerX * maxWidthPx - tooltipWidthPx / 2)
                .coerceIn(marginPx, maxWidthPx - tooltipWidthPx - marginPx)
            val y = (pos.centerY * maxHeightPx - tooltipHeightPx - aboveOffsetPx)
                .coerceIn(marginPx, maxHeightPx - tooltipHeightPx - marginPx)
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
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Column {
            BasicText(
                text = result.format.name,
                style = TextStyle(color = TooltipFormatColor, fontSize = 10.sp)
            )
            BasicText(
                text = result.rawValue,
                style = TextStyle(
                    color = TooltipValueColor,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal expect fun PlatformBarcodeScanner(
    modifier: Modifier,
    formats: List<BarcodeFormat>,
    onBarcodeDetected: (BarcodeResult) -> Unit
)

/**
 * Iteratively pushes overlapping tooltip rectangles apart until none intersect or
 * [maxIterations] is reached. Each pass resolves every overlapping pair by shifting
 * both participants equally along the axis with the smaller overlap, then clamps them
 * back within the container. Exits early when a pass produces no overlaps.
 */
private fun resolveCollisions(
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
                a.x = a.x.coerceIn(0f, containerWidthPx - widthPx)
                a.y = a.y.coerceIn(0f, containerHeightPx - heightPx)
                b.x = b.x.coerceIn(0f, containerWidthPx - widthPx)
                b.y = b.y.coerceIn(0f, containerHeightPx - heightPx)
            }
        }
        if (!anyOverlap) return rects
    }
    return rects
}
