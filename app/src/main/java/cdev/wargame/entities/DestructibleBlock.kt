package cdev.wargame.entities

import cdev.wargame.core.Vector2
import kotlin.math.abs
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
         */
        fun spawnInPolygon(
            points: List<Vector2>,
            blockSize: Float,
            gap: Float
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
            val startX = floor(minX / step) * step
            val startY = floor(minY / step) * step

            val result = mutableListOf<DestructibleBlock>()
            var y = startY
            while (y <= maxY) {
                var x = startX
                while (x <= maxX) {
                    if (containsPoint(x, y, points)) {
                        result.add(DestructibleBlock(Vector2(x, y), blockSize))
                    }
                    x += step
                }
                y += step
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

