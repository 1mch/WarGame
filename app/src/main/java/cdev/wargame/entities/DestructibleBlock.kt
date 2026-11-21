package cdev.wargame.entities

import cdev.wargame.core.GameConfig
import cdev.wargame.core.Vector2
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/**
 * A single destructible square tile spawned inside a DestructibleRegion.
 * When any unit collides with it, both the square and the unit are destroyed.
 */
class DestructibleBlock(
    val position: Vector2,
    val size: Float
) {
    val halfSize: Float = size * 0.5f
    var isDestroyed: Boolean = false

    /**
     * Circle-vs-AABB collision test between a unit circle and this axis-aligned square.
     */
    fun intersectsCircle(center: Vector2, radius: Float): Boolean {
        val dx = (abs(center.x - position.x) - halfSize).coerceAtLeast(0f)
        val dy = (abs(center.y - position.y) - halfSize).coerceAtLeast(0f)
        return dx * dx + dy * dy <= radius * radius
    }

    companion object {
        /**
         * Generates a regular grid (checkerboard/matrix) of square [DestructibleBlock]s
         * inside the given polygon [points], separated by [gap] logical points.
         * [alignX] / [alignY] control center symmetry along each axis:
         * - `"block"`: 1 block is centered on the region midpoint (odd symmetry)
         * - `"gap"`: gap is centered on the region midpoint, with 1 block on each side (even symmetry)
         */
        fun spawnInPolygon(
            points: List<Vector2>,
            blockSize: Float,
            gap: Float,
            alignX: String = GameConfig.DESTRUCTIBLE_BLOCK_DEFAULT_ALIGN_X,
            alignY: String = GameConfig.DESTRUCTIBLE_BLOCK_DEFAULT_ALIGN_Y
        ): List<DestructibleBlock> {
            if (points.size < 3 || blockSize <= 0f) return emptyList()

            var minX = points[0].x
            var maxX = points[0].x
            var minY = points[0].y
            var maxY = points[0].y
            for (i in 1 until points.size) {
                val p = points[i]
                if (p.x < minX) minX = p.x
                if (p.x > maxX) maxX = p.x
                if (p.y < minY) minY = p.y
                if (p.y > maxY) maxY = p.y
            }

            val step = (blockSize + gap).coerceAtLeast(1f)
            val offsetX = if (alignX.equals("gap", ignoreCase = true)) step * 0.5f else 0f
            val offsetY = if (alignY.equals("gap", ignoreCase = true)) step * 0.5f else 0f
            val originX = (minX + maxX) * 0.5f + offsetX
            val originY = (minY + maxY) * 0.5f + offsetY

            val kMinX = floor((minX - originX) / step).toInt()
            val kMaxX = ceil((maxX - originX) / step).toInt()
            val kMinY = floor((minY - originY) / step).toInt()
            val kMaxY = ceil((maxY - originY) / step).toInt()

            val result = mutableListOf<DestructibleBlock>()
            for (ky in kMinY..kMaxY) {
                val y = originY + ky * step
                for (kx in kMinX..kMaxX) {
                    val x = originX + kx * step
                    if (containsPoint(x, y, points)) {
                        result.add(DestructibleBlock(Vector2(x, y), blockSize))
                    }
                }
            }
            return result
        }

        private fun containsPoint(px: Float, py: Float, points: List<Vector2>): Boolean {
            val n = points.size
            if (n < 3) return false
            var inside = false
            var j = n - 1
            for (i in 0 until n) {
                val xi = points[i].x
                val yi = points[i].y
                val xj = points[j].x
                val yj = points[j].y
                val intersects = ((yi > py) != (yj > py)) &&
                    (px < (xj - xi) * (py - yi) / (yj - yi) + xi)
                if (intersects) {
                    inside = !inside
                }
                j = i
            }
            return inside
        }
    }
}

