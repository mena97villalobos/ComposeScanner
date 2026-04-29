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
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.delay

private data class ActiveDetection(val result: BarcodeResult, val lastSeen: TimeMark)

private val TooltipBackground = Color(0xDD101827)
private val TooltipBorder = Color(0xFF38BDF8)
private val TooltipFormatColor = Color(0xFF38BDF8)
private val TooltipValueColor = Color.White
private val TooltipWidth = 180.dp
private val TooltipEstimatedHeight = 56.dp

/**
 * Displays a live camera viewfinder that scans for barcodes.
 *
 * A tooltip is drawn over each detected barcode showing its format and value.
 * Tapping a tooltip selects that barcode, fires [onBarcodeSelected], and clears
 * all tooltips — the caller is responsible for removing the composable if desired.
 *
 * Multiple barcodes visible simultaneously each receive their own tooltip.
 * Tooltips disappear automatically ~2 seconds after the barcode leaves the frame.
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

        activeDetections.forEach { (rawValue, detection) ->
            key(rawValue) {
                val pos = detection.result.bounds ?: BarcodeRect(0.5f, 0.5f)

                with(density) {
                    val centerXDp = (pos.centerX * maxWidthPx).toDp()
                    val centerYDp = (pos.centerY * maxHeightPx).toDp()
                    val maxWDp = maxWidthPx.toDp()
                    val maxHDp = maxHeightPx.toDp()

                    val offsetX = (centerXDp - TooltipWidth / 2)
                        .coerceIn(8.dp, maxWDp - TooltipWidth - 8.dp)
                    val offsetY = (centerYDp - TooltipEstimatedHeight - 10.dp)
                        .coerceIn(8.dp, maxHDp - TooltipEstimatedHeight - 8.dp)

                    BarcodeTooltip(
                        result = detection.result,
                        modifier = Modifier.absoluteOffset(x = offsetX, y = offsetY),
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
