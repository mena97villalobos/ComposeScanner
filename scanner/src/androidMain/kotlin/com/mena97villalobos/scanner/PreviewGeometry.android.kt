package com.mena97villalobos.scanner

import android.graphics.Rect
import android.view.View
import androidx.camera.view.PreviewView
import kotlin.math.max

/**
 * Live size of the [PreviewView], readable from the camera analysis thread.
 *
 * `View.getWidth()`/`getHeight()` are written by the main thread during layout, so the analyzer —
 * which runs on a background executor — reads them through these `@Volatile` fields instead.
 */
internal class PreviewGeometry {
    @Volatile
    var viewWidth: Int = 0

    @Volatile
    var viewHeight: Int = 0
}

/** Keeps [geometry] in sync with the view's laid-out size. */
internal fun PreviewView.trackGeometry(geometry: PreviewGeometry): View.OnLayoutChangeListener {
    val listener = View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
        geometry.viewWidth = v.width
        geometry.viewHeight = v.height
    }
    geometry.viewWidth = width
    geometry.viewHeight = height
    addOnLayoutChangeListener(listener)
    return listener
}

/**
 * Maps a barcode bounding box from analysis-image space into normalized preview space.
 *
 * ML Kit reports `boundingBox` in the coordinate space of the rotated analysis frame, but the
 * viewfinder is a [PreviewView] using `FILL_CENTER`, which scales the frame to cover the view and
 * crops the overflow. Normalizing against the raw frame therefore places tooltips off-target by
 * up to ~19% of the view's width whenever the analysis and view aspect ratios differ (the common
 * case: a 4:3 analysis stream in a full-screen portrait view).
 *
 * This reproduces the `FILL_CENTER` transform: scale by the larger of the two axis ratios, then
 * take the centred visible window of the frame and normalize within it.
 *
 * @param box Barcode bounds in rotated analysis-frame pixels.
 * @param rotatedFrameWidth Analysis frame width after [android.media.Image] rotation is applied.
 * @param rotatedFrameHeight Analysis frame height after rotation is applied.
 * @param viewWidth Current [PreviewView] width in pixels.
 * @param viewHeight Current [PreviewView] height in pixels.
 * @return Normalized centre in `[0, 1]` preview space, or `null` when any dimension is not yet
 *   known (the view has not been laid out), in which case the caller should omit bounds rather
 *   than report a wrong position.
 */
internal fun mapToPreviewSpace(
    box: Rect,
    rotatedFrameWidth: Float,
    rotatedFrameHeight: Float,
    viewWidth: Int,
    viewHeight: Int
): BarcodeRect? = mapCenterToPreviewSpace(
    boxCenterX = box.exactCenterX(),
    boxCenterY = box.exactCenterY(),
    rotatedFrameWidth = rotatedFrameWidth,
    rotatedFrameHeight = rotatedFrameHeight,
    viewWidth = viewWidth,
    viewHeight = viewHeight
)

/**
 * The pure arithmetic behind [mapToPreviewSpace], taking a bare centre point.
 *
 * Split out from the `Rect` overload so it is unit-testable on the JVM: `android.graphics.Rect`
 * is a stub in `android.jar` and throws "not mocked" from a host test.
 */
internal fun mapCenterToPreviewSpace(
    boxCenterX: Float,
    boxCenterY: Float,
    rotatedFrameWidth: Float,
    rotatedFrameHeight: Float,
    viewWidth: Int,
    viewHeight: Int
): BarcodeRect? {
    if (rotatedFrameWidth <= 0f || rotatedFrameHeight <= 0f) return null
    if (viewWidth <= 0 || viewHeight <= 0) return null

    // FILL_CENTER: the frame is scaled until it covers both axes, so the larger ratio wins.
    val scale = max(viewWidth / rotatedFrameWidth, viewHeight / rotatedFrameHeight)
    val visibleWidth = viewWidth / scale
    val visibleHeight = viewHeight / scale
    val offsetX = (rotatedFrameWidth - visibleWidth) / 2f
    val offsetY = (rotatedFrameHeight - visibleHeight) / 2f

    return BarcodeRect(
        centerX = (boxCenterX - offsetX) / visibleWidth,
        centerY = (boxCenterY - offsetY) / visibleHeight
    )
}
