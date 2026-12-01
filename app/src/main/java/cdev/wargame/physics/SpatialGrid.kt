package cdev.wargame.physics

import kotlin.math.floor

/**
 * Fast, zero-allocation-per-frame 2D uniform spatial hash grid for logical battlefield coordinates.
 * Turns O(N^2) unit separation/clashes and O(N*B) block collisions into O(N) local 3x3 cell lookups.
 */
class SpatialGrid<T>(
    private val cellSize: Float = 20f,
    private val minX: Float = -260f,
    private val maxX: Float = 260f,
    private val minY: Float = -400f,
    private val maxY: Float = 400f
) {
    private val invCellSize: Float = 1f / cellSize
    @PublishedApi internal val cols: Int = floor((maxX - minX) / cellSize).toInt() + 1
    @PublishedApi internal val rows: Int = floor((maxY - minY) / cellSize).toInt() + 1
    @PublishedApi internal val buckets: Array<ArrayList<T>> = Array(cols * rows) { ArrayList(8) }
    private val usedIndices = IntArray(cols * rows)
    private var usedCount: Int = 0

    fun clear() {
        for (i in 0 until usedCount) {
            buckets[usedIndices[i]].clear()
        }
        usedCount = 0
    }

    fun insert(item: T, x: Float, y: Float) {
        val cx = cellX(x)
        val cy = cellY(y)
        val idx = cy * cols + cx
        val bucket = buckets[idx]
        if (bucket.isEmpty()) {
            usedIndices[usedCount++] = idx
        }
        bucket.add(item)
    }

    /**
     * Iterates over all items in the 3x3 neighborhood (or wider [cellRadius]) around (x, y).
     */
    inline fun forEachNearby(x: Float, y: Float, cellRadius: Int = 1, action: (T) -> Unit) {
        val cx = cellX(x)
        val cy = cellY(y)
        val minCx = (cx - cellRadius).coerceAtLeast(0)
        val maxCx = (cx + cellRadius).coerceAtMost(cols - 1)
        val minCy = (cy - cellRadius).coerceAtLeast(0)
        val maxCy = (cy + cellRadius).coerceAtMost(rows - 1)

        for (ry in minCy..maxCy) {
            val rowOffset = ry * cols
            for (rx in minCx..maxCx) {
                val bucket = buckets[rowOffset + rx]
                val size = bucket.size
                for (i in 0 until size) {
                    action(bucket[i])
                }
            }
        }
    }

    @PublishedApi
    internal fun cellX(x: Float): Int =
        floor((x - minX) * invCellSize).toInt().coerceIn(0, cols - 1)

    @PublishedApi
    internal fun cellY(y: Float): Int =
        floor((y - minY) * invCellSize).toInt().coerceIn(0, rows - 1)
}
