package com.mena97villalobos.scanner

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Verifies the `FILL_CENTER` coordinate mapping.
 *
 * The bug this replaces: bounding boxes were normalized against the raw analysis frame while the
 * viewfinder crops that frame to fill the view, displacing tooltips by up to ~19% of the view
 * width for the common case of a 4:3 analysis stream in a full-screen portrait view.
 */
class PreviewGeometryTest {

    @Test
    fun theFrameCentreMapsToTheViewCentreRegardlessOfAspectRatio() {
        val mapped = mapCenterToPreviewSpace(
            boxCenterX = 240f,
            boxCenterY = 320f,
            rotatedFrameWidth = 480f,
            rotatedFrameHeight = 640f,
            viewWidth = 1080,
            viewHeight = 2400
        )
        assertNotNull(mapped)
        assertEquals(0.5f, mapped.centerX, 1e-4f)
        assertEquals(0.5f, mapped.centerY, 1e-4f)
    }

    @Test
    fun anIdenticalAspectRatioIsAPlainScale() {
        // 480x640 frame into a 480x640 view: no crop, so normalization is the naive division.
        val mapped = mapCenterToPreviewSpace(
            boxCenterX = 120f,
            boxCenterY = 480f,
            rotatedFrameWidth = 480f,
            rotatedFrameHeight = 640f,
            viewWidth = 480,
            viewHeight = 640
        )
        assertNotNull(mapped)
        assertEquals(0.25f, mapped.centerX, 1e-4f)
        assertEquals(0.75f, mapped.centerY, 1e-4f)
    }

    @Test
    fun horizontalCropIsAccountedForOnATallerView() {
        // 4:3 portrait frame (480x640) in a 20:9 view: the view is relatively taller, so height
        // drives the scale and the frame is cropped horizontally. A point at the frame's left
        // edge therefore falls OUTSIDE the visible window, i.e. below 0.
        val mapped = mapCenterToPreviewSpace(
            boxCenterX = 0f,
            boxCenterY = 320f,
            rotatedFrameWidth = 480f,
            rotatedFrameHeight = 640f,
            viewWidth = 1080,
            viewHeight = 2400
        )
        assertNotNull(mapped)
        assertTrue(mapped.centerX < 0f, "expected the frame's left edge to be cropped away")
        assertEquals(0.5f, mapped.centerY, 1e-4f)
    }

    @Test
    fun theNaiveMappingWouldHaveBeenWrongByAMeasurableMargin() {
        // Quarter-width point in the frame. The naive (pre-fix) answer was 0.25; with the
        // FILL_CENTER crop applied the true position is meaningfully different.
        val mapped = mapCenterToPreviewSpace(
            boxCenterX = 120f,
            boxCenterY = 320f,
            rotatedFrameWidth = 480f,
            rotatedFrameHeight = 640f,
            viewWidth = 1080,
            viewHeight = 2400
        )
        assertNotNull(mapped)
        val naive = 0.25f
        assertTrue(
            kotlin.math.abs(mapped.centerX - naive) > 0.05f,
            "expected the crop correction to move the point away from the naive $naive, got ${mapped.centerX}"
        )
    }

    @Test
    fun verticalCropIsAccountedForOnAWiderView() {
        // Landscape view, portrait frame: width drives the scale and the frame is cropped
        // vertically instead.
        val mapped = mapCenterToPreviewSpace(
            boxCenterX = 240f,
            boxCenterY = 0f,
            rotatedFrameWidth = 480f,
            rotatedFrameHeight = 640f,
            viewWidth = 2400,
            viewHeight = 1080
        )
        assertNotNull(mapped)
        assertEquals(0.5f, mapped.centerX, 1e-4f)
        assertTrue(mapped.centerY < 0f, "expected the frame's top edge to be cropped away")
    }

    @Test
    fun mappingIsSkippedUntilTheViewHasBeenLaidOut() {
        // Reporting a wrong position is worse than reporting none.
        assertNull(mapCenterToPreviewSpace(10f, 10f, 480f, 640f, viewWidth = 0, viewHeight = 0))
        assertNull(mapCenterToPreviewSpace(10f, 10f, 480f, 640f, viewWidth = 1080, viewHeight = 0))
    }

    @Test
    fun mappingIsSkippedForADegenerateFrame() {
        assertNull(mapCenterToPreviewSpace(10f, 10f, 0f, 640f, 1080, 2400))
        assertNull(mapCenterToPreviewSpace(10f, 10f, 480f, 0f, 1080, 2400))
    }

    @Test
    fun geometryIsReadableAfterBeingWritten() {
        val geometry = PreviewGeometry()
        assertEquals(0, geometry.viewWidth)
        geometry.viewWidth = 1080
        geometry.viewHeight = 2400
        assertEquals(1080, geometry.viewWidth)
        assertEquals(2400, geometry.viewHeight)
    }
}
