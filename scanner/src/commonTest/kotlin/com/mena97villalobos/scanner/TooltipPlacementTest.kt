package com.mena97villalobos.scanner

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Geometry tests for the tooltip overlay.
 *
 * The regression these guard against is concrete: `Float.coerceIn` throws
 * `IllegalArgumentException` on an inverted range, and the placement code produced exactly that
 * whenever the scanner was composed in a container too small to hold one tooltip.
 */
class TooltipPlacementTest {

    private val width = 180f
    private val height = 56f

    @Test
    fun clampWithinBehavesLikeCoerceInOnAValidRange() {
        assertEquals(5f, 5f.clampWithin(0f, 10f))
        assertEquals(0f, (-3f).clampWithin(0f, 10f))
        assertEquals(10f, 42f.clampWithin(0f, 10f))
    }

    @Test
    fun clampWithinDegradesToTheLowerBoundOnAnInvertedRange() {
        // coerceIn(8f, 4f) throws; the scanner must never crash the host on a layout quirk.
        assertEquals(8f, 100f.clampWithin(8f, 4f))
        assertEquals(8f, (-100f).clampWithin(8f, 4f))
    }

    @Test
    fun clampWithinHandlesADegenerateSingleValueRange() {
        assertEquals(3f, 99f.clampWithin(3f, 3f))
    }

    @Test
    fun aSinglePlacementIsReturnedUntouched() {
        val only = listOf(TooltipPlacement("a", 10f, 20f))
        val resolved = resolveCollisions(only, width, height, 1000f, 1000f)
        assertEquals(1, resolved.size)
        assertEquals(10f, resolved[0].x)
        assertEquals(20f, resolved[0].y)
    }

    @Test
    fun anEmptyListIsReturnedUntouched() {
        assertTrue(resolveCollisions(emptyList(), width, height, 1000f, 1000f).isEmpty())
    }

    @Test
    fun identicallyPositionedTooltipsArePushedApart() {
        val stacked = listOf(
            TooltipPlacement("a", 400f, 400f),
            TooltipPlacement("b", 400f, 400f)
        )
        val resolved = resolveCollisions(stacked, width, height, 1000f, 1000f)
        assertNoOverlaps(resolved)
    }

    @Test
    fun manyOverlappingTooltipsAllEndUpInsideTheContainer() {
        val crowd = (0 until 8).map { TooltipPlacement("k$it", 500f, 500f) }
        val resolved = resolveCollisions(crowd, width, height, 1000f, 1000f)

        assertEquals(8, resolved.size)
        resolved.forEach {
            assertTrue(it.x >= 0f && it.x <= 1000f - width, "x out of bounds: ${it.x}")
            assertTrue(it.y >= 0f && it.y <= 1000f - height, "y out of bounds: ${it.y}")
        }
    }

    @Test
    fun alreadySeparatedTooltipsAreLeftWhereTheyAre() {
        val separated = listOf(
            TooltipPlacement("a", 0f, 0f),
            TooltipPlacement("b", 500f, 500f)
        )
        val resolved = resolveCollisions(separated, width, height, 1000f, 1000f)
        assertEquals(0f, resolved[0].x)
        assertEquals(500f, resolved[1].x)
    }

    @Test
    fun everyInputKeySurvivesResolution() {
        val placements = (0 until 5).map { TooltipPlacement("key$it", 100f * it, 100f) }
        val resolved = resolveCollisions(placements, width, height, 1000f, 1000f)
        assertEquals(placements.map { it.key }.toSet(), resolved.map { it.key }.toSet())
    }

    @Test
    fun resolutionTerminatesWhenTheContainerIsSmallerThanTheTooltips() {
        // Cannot possibly be satisfied — the contract is that it returns, not that it succeeds.
        val crowd = (0 until 6).map { TooltipPlacement("k$it", 0f, 0f) }
        val resolved = resolveCollisions(crowd, width, height, 100f, 30f)
        assertEquals(6, resolved.size)
    }

    @Test
    fun theInputListIsNotMutated() {
        val original = TooltipPlacement("a", 400f, 400f)
        val placements = listOf(original, TooltipPlacement("b", 400f, 400f))
        resolveCollisions(placements, width, height, 1000f, 1000f)
        assertEquals(400f, original.x)
        assertEquals(400f, original.y)
    }

    private fun assertNoOverlaps(placements: List<TooltipPlacement>) {
        for (i in placements.indices) {
            for (j in i + 1 until placements.size) {
                val a = placements[i]
                val b = placements[j]
                val separated = abs(b.x - a.x) >= width || abs(b.y - a.y) >= height
                assertTrue(separated, "'${a.key}' and '${b.key}' still overlap: $a / $b")
            }
        }
    }
}
