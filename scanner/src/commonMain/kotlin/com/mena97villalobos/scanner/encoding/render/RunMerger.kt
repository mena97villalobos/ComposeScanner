// Original code: not derived from ZXing.
package com.mena97villalobos.scanner.encoding.render

import com.mena97villalobos.scanner.BarcodeMatrix

/**
 * The dark modules of a matrix as disjoint rectangles in module units, produced by
 * [mergeDarkModules]. Stored packed (x, y, width, height per rectangle) because a large symbol has
 * thousands of them.
 *
 * @property count the number of rectangles.
 */
internal class ModuleRects(private val packed: IntArray, val count: Int) {
    /** Left column of rectangle [i]. */
    fun x(i: Int): Int = packed[4 * i]

    /** Top row of rectangle [i]. */
    fun y(i: Int): Int = packed[4 * i + 1]

    /** Width of rectangle [i], in modules. */
    fun width(i: Int): Int = packed[4 * i + 2]

    /** Height of rectangle [i], in modules. */
    fun height(i: Int): Int = packed[4 * i + 3]
}

/**
 * Covers exactly the dark modules of [matrix] with disjoint rectangles: each row is split into
 * horizontal runs of dark modules, and a run is merged into the rectangle above it when the row
 * above has a run with the same start and end. Linear symbols (one row) become one rectangle per
 * bar, and PDF417's repeated rows collapse into one rectangle per bar and row group.
 *
 * The order is deterministic: by top row, then by left column. Both the Compose path and the SVG
 * are built from this list, so they draw the same shapes.
 */
internal fun mergeDarkModules(matrix: BarcodeMatrix): ModuleRects {
    val width = matrix.width
    val maxRuns = (width + 1) / 2
    var out = IntArray(64)
    var count = 0

    // Runs of the previous row and of the current row: start, end (exclusive) and the index of
    // the rectangle each belongs to. Swapped after every row.
    var previousStart = IntArray(maxRuns)
    var previousEnd = IntArray(maxRuns)
    var previousRect = IntArray(maxRuns)
    var previousCount = 0
    var currentStart = IntArray(maxRuns)
    var currentEnd = IntArray(maxRuns)
    var currentRect = IntArray(maxRuns)

    for (y in 0 until matrix.height) {
        var currentCount = 0
        var p = 0
        var x = 0
        while (x < width) {
            if (!matrix[x, y]) {
                x++
                continue
            }
            val start = x
            while (x < width && matrix[x, y]) x++
            val end = x
            while (p < previousCount && previousStart[p] < start) p++
            val rect = if (p < previousCount && previousStart[p] == start && previousEnd[p] == end) {
                val index = previousRect[p]
                out[4 * index + 3]++
                index
            } else {
                if (4 * (count + 1) > out.size) out = out.copyOf(out.size * 2)
                out[4 * count] = start
                out[4 * count + 1] = y
                out[4 * count + 2] = end - start
                out[4 * count + 3] = 1
                count++
                count - 1
            }
            currentStart[currentCount] = start
            currentEnd[currentCount] = end
            currentRect[currentCount] = rect
            currentCount++
        }
        val swapStart = previousStart
        val swapEnd = previousEnd
        val swapRect = previousRect
        previousStart = currentStart
        previousEnd = currentEnd
        previousRect = currentRect
        previousCount = currentCount
        currentStart = swapStart
        currentEnd = swapEnd
        currentRect = swapRect
    }
    return ModuleRects(out, count)
}
